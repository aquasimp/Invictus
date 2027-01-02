package college.invictus.data;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.sql.SQLException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import javax.sql.DataSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.*;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

/**
 * Optional AppSail profile. The local H2 file is a disposable working copy.
 * The paired Site owns the durable, private backup and conditionally replaces
 * it by ETag. A stale instance must reload before doing more work.
 */
@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(name="invictus.site.key-digest")
public class SiteStorage {
  private static final org.slf4j.Logger LOG=LoggerFactory.getLogger(SiteStorage.class);
  private static final String EMPTY="empty";
  private static final long MAX_FILE=96L*1024*1024;
  private final Path dir, file;
  private final DriverManagerDataSource db;
  private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6))
      .followRedirects(HttpClient.Redirect.NEVER).build();
  private final String origin;
  private final URI storage;
  private final byte[] digest;
  private volatile boolean ready;
  private String version;
  private String key;

  public SiteStorage(@Value("${invictus.site.origin}") String origin,
                     @Value("${invictus.site.key-digest}") String fingerprint,
                     @Value("${spring.datasource.password:}") String password,
                     @Value("${invictus.node:node}") String node) throws IOException {
    if(!origin.matches("https://[a-z0-9.-]+|http://127[.]0[.]0[.]1:[0-9]+"))
      throw new IllegalArgumentException("Use the public HTTPS Site origin");
    this.origin=origin;
    storage=URI.create(origin+"/_invictus/state");
    digest=HexFormat.of().parseHex(fingerprint);
    if(digest.length!=32)throw new IllegalArgumentException("Invalid Site gateway fingerprint");
    // Some AppSail extractors do not keep the Unix execute bit on uploaded binaries.
    if("./node".equals(node) && Files.isRegularFile(Path.of(node),LinkOption.NOFOLLOW_LINKS)
        && !Files.isExecutable(Path.of(node)) && !new File(node).setExecutable(true,true))
      LOG.warn("The packaged Node runtime is not executable");
    dir=Files.createTempDirectory("invictus-store-");
    file=dir.resolve("app.mv.db");
    db=new DriverManagerDataSource("jdbc:h2:file:"+dir.resolve("app").toAbsolutePath()
        +";DB_CLOSE_DELAY=-1;WRITE_DELAY=0;CACHE_SIZE=8192;LOCK_TIMEOUT=15000","sa",password);
  }

  @Bean DataSource dataSource() {return db;}
  @EventListener(ApplicationReadyEvent.class) void ready(){ready=true;}

  private boolean trusted(String credential) {
    if(credential==null||credential.length()!=64)return false;
    try {
      return MessageDigest.isEqual(digest,MessageDigest.getInstance("SHA-256")
          .digest(credential.getBytes(StandardCharsets.US_ASCII)));
    } catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
  }
  private HttpRequest.Builder request(){
    // Use a fresh URL as well as cache directives for every trip through the edge.
    URI endpoint=URI.create(storage+"?request="+java.util.UUID.randomUUID());
    return HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(24))
        .header("X-Invictus-Storage",key).header("Cache-Control","no-cache, no-store");
  }
  private static String tag(HttpResponse<?> result)throws IOException{
    return result.headers().firstValue("X-Invictus-Version")
        .filter(v->v.matches("[A-Za-z0-9-]{8,100}")).orElseThrow(()->new IOException("Missing storage version"));
  }

  private void synchronize(String expected)throws IOException,InterruptedException,SQLException {
    if(version!=null&&version.equals(expected))return;
    if(EMPTY.equals(expected)&&version==null) {
      save(EMPTY);
      return;
    }
    var res=http.send(request().GET().build(),HttpResponse.BodyHandlers.ofInputStream());
    Path next=dir.resolve("incoming");
    String current;
    try(var raw=res.body()){
      if(res.statusCode()!=200)throw new IOException("Restore returned "+res.statusCode());
      current=tag(res);
      if(expected!=null&&!current.equals(expected))
        throw new IOException("Checkpoint changed during restore");
      if(current.equals(version))return;
      try(var zip=new ZipInputStream(raw);var out=Files.newOutputStream(next)){
        var entry=zip.getNextEntry();
        if(entry==null||!entry.getName().equals("app.mv.db"))throw new IOException("Unexpected database archive");
        byte[] buffer=new byte[65536];
        long bytes=0;
        for(int n;(n=zip.read(buffer))!=-1;){
          if((bytes+=n)>MAX_FILE)throw new IOException("Database exceeds working disk budget");
          out.write(buffer,0,n);
        }
        if(bytes==0||zip.getNextEntry()!=null)throw new IOException("Invalid database backup");
      }
    }
    version="reload";
    try(var c=db.getConnection();var stmt=c.createStatement()){stmt.execute("SHUTDOWN");}
    Files.move(next,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
    new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(db);
    version=current;
    try(var c=db.getConnection();var stmt=c.createStatement();var rows=stmt.executeQuery(
        "select (select count(*) from account), (select count(*) from coding_solution)")){
      rows.next();
      LOG.info("Restored confirmed Site checkpoint ({} bytes), accounts={}, coding results={}",
          res.headers().firstValueAsLong("Content-Length").orElse(-1),rows.getLong(1),rows.getLong(2));
    }
  }

  private long changeNumber()throws SQLException {
    // Connection settings change the database-wide counter even on reads.
    try(var c=db.getConnection();var stmt=c.createStatement();var rows=stmt.executeQuery(
        "select max(last_modification) from information_schema.tables where table_schema='PUBLIC' and table_type='BASE TABLE'")){
      rows.next();
      return rows.getLong(1);
    }
  }

  private static byte[] checksum(InputStream stream)throws IOException {
    try {
      var sha=MessageDigest.getInstance("SHA-256");
      byte[] buffer=new byte[65536];
      long length=0;
      for(int n;(n=stream.read(buffer))!=-1;){
        if((length+=n)>64L*1024*1024)throw new IOException("Checkpoint exceeds verification budget");
        sha.update(buffer,0,n);
      }
      return sha.digest();
    }catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
  }

  private void save(String base)throws SQLException,IOException,InterruptedException {
    version="reload"; // Never serve a write that the object store did not acknowledge.
    var archive=dir.resolve("checkpoint.zip");
    try {
      // No requests or background writers run concurrently under the storage lock.
      // Finish H2's on-disk commit before capturing the file for another process.
      try(var c=db.getConnection();var stmt=c.createStatement()){stmt.execute("SHUTDOWN");}
      if(Files.size(file)>MAX_FILE)throw new IOException("Database exceeds checkpoint budget");
      try(var zip=new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(archive)))){
        zip.putNextEntry(new ZipEntry("app.mv.db"));
        Files.copy(file,zip);
        zip.closeEntry();
      }
      if(Files.size(archive)>64L*1024*1024)
        throw new IOException("Database exceeds checkpoint budget");
      byte[] local;
      try(var input=Files.newInputStream(archive)){local=checksum(input);}
      var result=http.send(request().header("X-Invictus-Version",base)
          .header("Content-Type","application/octet-stream")
          .PUT(HttpRequest.BodyPublishers.ofFile(archive)).build(), HttpResponse.BodyHandlers.discarding());
      if(result.statusCode()!=200)throw new IOException("Checkpoint returned "+result.statusCode());
      String committed=tag(result);
      var receipt=http.send(request().GET().build(),HttpResponse.BodyHandlers.ofInputStream());
      try(var input=receipt.body()){
        if(receipt.statusCode()!=200||!committed.equals(tag(receipt))
            ||!MessageDigest.isEqual(local,checksum(input)))
          throw new IOException("Checkpoint read-back failed");
      }
      version=committed;
      LOG.info("Verified stored checkpoint ({} bytes)",Files.size(archive));
    } finally {Files.deleteIfExists(archive);}
  }

  // Only jobs which have a configured external provider can change data.
  @Bean ThreadPoolTaskScheduler taskScheduler(
      @Value("${invictus.stripe.key:}") String stripe, @Value("${invictus.connect.ats:}") String ats,
      @Value("${invictus.connect.slack:}") String slack){
    var scheduler=new ThreadPoolTaskScheduler();
    scheduler.setTaskDecorator(task->()->{
      if(stripe.isBlank()&&ats.isBlank()&&slack.isBlank())return;
      synchronized(SiteStorage.this){
        if(key==null||!ready)return;
        try {
          synchronize(null);
          long before=changeNumber();
          try {task.run();} finally {if(before!=changeNumber())save(version);}
        }catch(Exception failure){
          version="reload";
          LOG.warn("Background work deferred: {}",failure.getClass().getSimpleName());
        }
      }
    });
    return scheduler;
  }

  @Bean FilterRegistrationBean<OncePerRequestFilter> siteGateway(){
    var filter=new OncePerRequestFilter(){
      @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)
          throws IOException,ServletException {
        String token=req.getHeader("X-Invictus-Gateway");
        if(!trusted(token)){
          if((req.getMethod().equals("GET")||req.getMethod().equals("HEAD"))&&req.getRequestURI().startsWith("/")){
            res.setStatus(302);
            res.setHeader("Location",origin+req.getRequestURI()+(req.getQueryString()==null?"":"?"+req.getQueryString()));
          }else res.setStatus(403);
          return;
        }
        res.setHeader("X-Invictus-Backend","appsail");
        String expected=req.getHeader("X-Invictus-Version");
        if(!ready||expected==null){res.setStatus(503);return;}
        runRequest(token,expected,req,res,chain);
      }
    };
    var registration=new FilterRegistrationBean<OncePerRequestFilter>(filter);
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE+10);
    return registration;
  }

  private synchronized void runRequest(String token,String expected,HttpServletRequest req,HttpServletResponse res,
                                      FilterChain chain)throws IOException,ServletException {
    key=token;
    var pending=new DeferredResponse(res);
    try {
      synchronize(expected);
      long before=changeNumber();
      try {chain.doFilter(req,pending);}
      finally {
        if(before!=changeNumber())save(version);
      }
    }catch(SQLException|InterruptedException|IOException ex){
      version="reload";
      if(ex instanceof InterruptedException)Thread.currentThread().interrupt();
      LOG.warn("Storage unavailable: {} {}",ex.getClass().getSimpleName(),ex instanceof IOException?ex.getMessage():"");
      var session=req.getSession(false);
      if(session!=null)session.invalidate();
      if(!res.isCommitted()){
        res.reset();
        res.setStatus(503);
        res.setHeader("Retry-After","3");
        res.setContentType("text/plain;charset=UTF-8");
        res.getWriter().write("Invictus could not confirm the latest changes. Reload and check before retrying.");
      }
      return;
    }
    pending.finish(res);
  }

  // A redirect must not signal success until the write is durable.
  private static final class DeferredResponse extends ContentCachingResponseWrapper {
    private String redirect;
    private int code;
    private String error;
    DeferredResponse(HttpServletResponse res){super(res);}
    @Override public void sendRedirect(String location){sendRedirect(location,302,true);}
    @Override public void sendRedirect(String location,int status,boolean clear){
      if(clear)resetBuffer();
      redirect=location;code=status;
    }
    @Override public void sendError(int status){sendError(status,null);}
    @Override public void sendError(int status,String message){code=status;error=message;}
    void finish(HttpServletResponse res)throws IOException {
      if(redirect!=null)res.sendRedirect(redirect,code,true);
      else if(code!=0)res.sendError(code,error);
      else copyBodyToResponse();
    }
  }
}
