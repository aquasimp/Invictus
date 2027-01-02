package college.invictus.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.fail;

import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class SiteStorageTest {
  private final String key = UUID.randomUUID().toString().replace("-", "").repeat(2);
  private record Snapshot(String version, byte[] content) {}
  private final AtomicReference<Snapshot> snapshot = new AtomicReference<>(new Snapshot("empty", null));

  private SiteStorage instance(String origin) throws Exception {
    String fingerprint = HexFormat.of().formatHex(
        MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.US_ASCII)));
    var app = new SiteStorage(origin, fingerprint, "", "node");
    new JdbcTemplate(app.dataSource()).execute("create table verify_state(id int primary key)");
    app.ready();
    return app;
  }

  private MockHttpServletResponse run(SiteStorage app, String method, String tag, FilterChain handler)
      throws Exception {
    var request = new MockHttpServletRequest(method, "/explore");
    if (tag != null) {
      request.addHeader("X-Invictus-Gateway", key);
      request.addHeader("X-Invictus-Version", tag);
    }
    var response = new MockHttpServletResponse();
    app.siteGateway().getFilter().doFilter(request, response, handler);
    return response;
  }

  @Test void requiresGatewayAndRestoresOnlyConfirmedWritesAcrossInstances() throws Exception {
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    var corruptNextRead = new AtomicBoolean();
    server.createContext("/_invictus/state", request -> {
      try (request) {
        if (!key.equals(request.getRequestHeaders().getFirst("X-Invictus-Storage"))) {
          request.sendResponseHeaders(403, -1);
          return;
        }
        Snapshot current = snapshot.get();
        if (request.getRequestMethod().equals("PUT")) {
          byte[] content = request.getRequestBody().readAllBytes();
          if (!current.version().equals(request.getRequestHeaders().getFirst("X-Invictus-Version"))) {
            request.sendResponseHeaders(412, -1);
            return;
          }
          current = new Snapshot(UUID.randomUUID().toString(), content);
          snapshot.set(current);
          request.getResponseHeaders().set("X-Invictus-Version", current.version());
          request.sendResponseHeaders(200, -1);
        } else {
          request.getResponseHeaders().set("X-Invictus-Version", current.version());
          request.sendResponseHeaders(200, current.content().length);
          byte[] copy = current.content().clone();
          if (corruptNextRead.getAndSet(false)) copy[0] ^= 1;
          request.getResponseBody().write(copy);
        }
      }
    });
    server.start();
    String origin = "http://127.0.0.1:" + server.getAddress().getPort();
    try {
      var first = instance(origin);
      var second = instance(origin);
      var db1 = new JdbcTemplate(first.dataSource());
      var db2 = new JdbcTemplate(second.dataSource());
      try {
        FilterChain deny = (req, res) -> fail("Direct access reached the application");
        assertThat(run(first, "GET", null, deny).getHeader("Location")).isEqualTo(origin + "/explore");
        assertThat(run(first, "POST", null, deny).getStatus()).isEqualTo(403);
        assertThat(snapshot.get().content()).isNull();
        var saved = run(first, "POST", "empty", (req, res) -> {
          db1.update("insert into verify_state values (1)");
          ((HttpServletResponse) res).sendRedirect("/explore/activity");
        });
        assertThat(saved.getRedirectedUrl()).isEqualTo("/explore/activity");
        String previous = snapshot.get().version();
        run(second, "GET", previous, (req, res) ->
            assertThat(db2.queryForList("select id from verify_state", Integer.class)).containsExactly(1));
        assertThat(snapshot.get().version()).isEqualTo(previous);
        run(first, "POST", previous, (req, res) -> db1.update("insert into verify_state values (2)"));
        String latest = snapshot.get().version();
        assertThat(latest).isNotEqualTo(previous);
        // A storage response for another version must not reach the handler.
        assertThat(run(first, "GET", previous, deny).getStatus()).isEqualTo(503);
        run(first, "GET", latest, (req, res) ->
            assertThat(db1.queryForList("select id from verify_state order by id", Integer.class))
                .containsExactly(1, 2));
        var conflict = run(second, "POST", previous, (req, res) -> {
          db2.update("insert into verify_state values (3)");
          ((HttpServletResponse) res).sendRedirect("/explore/activity");
        });
        assertThat(conflict.getStatus()).isEqualTo(503);
        assertThat(conflict.getRedirectedUrl()).isNull();
        run(second, "GET", latest, (req, res) ->
            assertThat(db2.queryForList("select id from verify_state order by id", Integer.class))
                .containsExactly(1, 2));
        assertThat(snapshot.get().version()).isEqualTo(latest);
        corruptNextRead.set(true);
        var unverified = run(first, "POST", latest, (req, res) -> {
          db1.update("insert into verify_state values (4)");
          ((HttpServletResponse) res).sendRedirect("/explore/activity");
        });
        assertThat(unverified.getStatus()).isEqualTo(503);
        assertThat(unverified.getRedirectedUrl()).isNull();
        assertThat(corruptNextRead.get()).isFalse();
        run(first, "GET", snapshot.get().version(), (req, res) ->
            assertThat(db1.queryForList("select id from verify_state order by id", Integer.class))
                .containsExactly(1, 2, 4));
      } finally {
        db1.execute("shutdown");
        db2.execute("shutdown");
      }
    } finally {
      server.stop(0);
    }
  }
}
