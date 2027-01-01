package college.invictus.service;

import static college.invictus.service.CareerService.require;
import college.invictus.domain.*;
import java.io.IOException;
import java.nio.file.*;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
public class CodeLabService {
  public record Example(List<Integer> input, int expected) {}
  public record Task(String key, String title, String prompt, List<Example> examples) {}
  private record Problem(Task task, List<Example> checks) {}
  public record Saved(String key, String source, boolean solved) {}
  public record Output(Integer actual, String error, boolean passed) {}
  public record Verdict(List<Output> examples, int hiddenPassed, int hiddenCount, boolean accepted) {}

  private static Example test(int expected, Integer... input) {
    return new Example(List.of(input),expected);
  }
  private static final List<Problem> TASKS = List.of(
      new Problem(new Task("peak","Peak queue",
          "Each integer is a change in the queue length. Starting at zero, return the highest length reached, including the starting point. The queue never becomes negative.",
          List.of(test(6,4,-2,4,-1),test(3,2,1,-3))),
          List.of(test(0),test(1,1,-1,1,-1),test(15,10,-9,14),test(7,0,3,4,0,-6),test(0,0,0))),
      new Problem(new Task("streak","Unbroken sprint",
          "Return the length of the longest strictly increasing contiguous run of integers. Return zero for an empty input.",
          List.of(test(3,4,1,2,7,0),test(1,5,5,5))),
          List.of(test(0),test(1,-1),test(3,-3,-2,-1,-1,0),test(4,3,2,3,4,8),test(1,4,3,2,1))),
      new Problem(new Task("pairs","Balance the ledger",
          "Count pairs of different indices i < j whose values sum to zero. Equal values at different indices count separately.",
          List.of(test(2,1,-1,1),test(1,0,0,5))),
          List.of(test(0),test(0,3,4),test(6,0,0,0,0),test(5,-2,2,2,-2,-1,1),test(3,-3,-3,-3,3))));
  private final JdbcTemplate db;
  private final JsonMapper json;
  private final Clock clock;
  private final String node;
  private final Semaphore slots = new Semaphore(2);
  private Path worker;

  public CodeLabService(JdbcTemplate db, JsonMapper json, Clock clock,
      @Value("${invictus.node:node}") String node) {
    this.db=db;
    this.json=json;
    this.clock=clock;
    this.node=node;
  }

  public static List<Task> tasks() { return TASKS.stream().map(Problem::task).toList(); }
  public List<Saved> saved(Participant p) {
    return db.query("select task,source_code,solved from coding_solution where member_id=?",
        (r,i)->new Saved(r.getString(1),r.getString(2),r.getBoolean(3)),p.id());
  }

  private synchronized Path worker() throws IOException {
    if (worker==null) {
      try (var resource=getClass().getResourceAsStream("/sandbox/worker.cjs")) {
        if (resource==null) throw new IOException("Build the QuickJS worker first.");
        Path path=Files.createTempFile("invictus-runner-", ".cjs");
        path.toFile().deleteOnExit();
        Files.copy(resource,path,StandardCopyOption.REPLACE_EXISTING);
        worker=path;
      }
    }
    return worker;
  }

  // Only the bundled QuickJS interpreter receives user source. The child is a fresh
  // process with no inherited credentials, no guest host bindings and a wall-time cap.
  private tools.jackson.databind.JsonNode execute(String code, List<Example> cases) {
    require(slots.tryAcquire(),"The coding runners are busy. Try again shortly.");
    Process process=null;
    try {
      var builder=new ProcessBuilder(node,"--permission","--max-old-space-size=64",worker().toString());
      builder.environment().keySet().removeIf(k->!Set.of("SYSTEMROOT","WINDIR","PATH").contains(k.toUpperCase(Locale.ROOT)));
      builder.redirectError(ProcessBuilder.Redirect.DISCARD);
      process=builder.start();
      Process child=process;
      byte[] payload=json.writeValueAsBytes(Map.of("source",code,"inputs",cases.stream().map(Example::input).toList()));
      var io=CompletableFuture.supplyAsync(()->{
        try {
          try (var out=child.getOutputStream()) {out.write(payload);}
          return child.getInputStream().readNBytes(8192);
        } catch (IOException ex) {throw new CompletionException(ex);}
      });
      if (!child.waitFor(5,TimeUnit.SECONDS)) throw new EventRuleException("Execution time limit exceeded.");
      if (child.exitValue()!=0) throw new EventRuleException("Runner stopped. Check memory use and Node 24 availability.");
      var result=json.readTree(io.get(1,TimeUnit.SECONDS));
      require(result!=null && result.isArray() && result.size()==cases.size(),"The runner returned an invalid result.");
      return result;
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      throw new EventRuleException("Execution interrupted.");
    } catch (IOException | ExecutionException | TimeoutException ex) {
      throw new EventRuleException("Runner unavailable. Check Node 24 and the packaged worker.");
    } finally {
      if (process!=null && process.isAlive()) process.destroyForcibly();
      slots.release();
    }
  }

  public record Trial(Long actual, String error) {}

  public Trial trial(String source, String raw) {
    String code=Rules.text(source,"Code",12000);
    require(raw.length()<=1500,"Use at most 100 integers.");
    var input=new ArrayList<Integer>();
    if(!raw.isBlank()) {
      String[] parts=raw.split(",",-1);
      require(parts.length<=100,"Use at most 100 integers.");
      for(String s:parts) {
        String n=s.strip();
        require(n.matches("-?[0-9]{1,9}"),"Separate your integers with commas. Use up to nine digits per integer.");
        input.add(Integer.valueOf(n));
      }
    }
    var value=execute(code,List.of(new Example(input,0))).get(0);
    return new Trial(value.path("answer").canConvertToLong()?value.get("answer").asLong():null,
        value.path("error").asString(""));
  }

  public Verdict run(Participant p, String key, String source, boolean submit) {
    var problem=TASKS.stream().filter(t->t.task().key().equals(key)).findFirst()
        .orElseThrow(()->new EventRuleException("Unknown coding task."));
    String code=Rules.text(source,"Code",12000);
    var examples=problem.task().examples();
    var cases=submit?Stream.concat(examples.stream(),problem.checks().stream()).toList():examples;
    var results=execute(code,cases);
    var output=new ArrayList<Output>();
    int hidden=0;
    for (int i=0;i<cases.size();i++) {
      var result=results.get(i);
      Integer actual=result.path("answer").canConvertToInt()?result.get("answer").asInt():null;
      boolean ok=Objects.equals(actual,cases.get(i).expected());
      if (i<examples.size()) output.add(new Output(actual,result.path("error").asString(""),ok));
      else if(ok) hidden++;
    }
    boolean pass=submit && hidden==problem.checks().size() && output.stream().allMatch(Output::passed);
    if (submit) {
      db.update("""
          merge into coding_solution d using (values(cast(? as bigint),cast(? as varchar))) v(member_id,task)
          on d.member_id=v.member_id and d.task=v.task
          when matched and (not d.solved or ?) then update set source_code=?,solved=?,updated_at=?
          when not matched then insert(member_id,task,source_code,solved,updated_at) values(v.member_id,v.task,?,?,?)
          """,p.id(),key,pass,code,pass,clock.millis(),code,pass,clock.millis());
    }
    return new Verdict(output,hidden,cases.size()-examples.size(),pass);
  }
}
