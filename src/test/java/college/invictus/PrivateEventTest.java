package college.invictus;

import static org.assertj.core.api.Assertions.*;

import college.invictus.data.Directory;
import college.invictus.domain.*;
import college.invictus.service.PeopleService;
import java.net.URI;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"invictus.admin-email=" + TestRoster.EMAIL,
      "invictus.admin-password=" + TestRoster.PASSWORD,
      "spring.datasource.url=jdbc:h2:mem:invictusPrivate",


    })
class PrivateEventTest {
  private static final Pattern CSRF = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"");
  @Autowired PeopleService people;
  @Autowired Directory directory;

  @Value("${local.server.port}")
  int port;

  @Test
  void privateEventProvidesSignInAndRestrictsTheDeskAndRoster() throws Exception {
    var client = HttpClient.newHttpClient();
    var base = URI.create("http://localhost:" + port);
    var login =
        client.send(
            HttpRequest.newBuilder(base.resolve("/login")).build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(login.statusCode()).isEqualTo(200);
    assertThat(login.body()).doesNotContain("Enter as Organiser");
    for (String path :
        List.of("/organiser", "/organiser/roster.csv", "/judge", "/participant/pass.png")) {
      var response =
          client.send(
              HttpRequest.newBuilder(base.resolve(path)).build(),
              HttpResponse.BodyHandlers.discarding());
      assertThat(response.statusCode()).as(path).isEqualTo(403);
    }
    var missingToken =
        HttpRequest.newBuilder(base.resolve("/organiser/publish"))
            .POST(HttpRequest.BodyPublishers.noBody())
            .build();
    assertThat(client.send(missingToken, HttpResponse.BodyHandlers.discarding()).statusCode())
        .isEqualTo(403);
    assertThat(people.signIn(TestRoster.EMAIL, TestRoster.PASSWORD).account())
        .isInstanceOf(Admin.class);
  }

  @Test
  void adminAssignsStaffAndControlsTheirCredentialsAndSessions() throws Exception {
    var admin = browser();
    var organiser = browser();
    var jury = browser();
    var guest = browser();
    assertThat(get(guest, "/admin").statusCode()).isEqualTo(403);
    assertThat(location(login(admin, TestRoster.EMAIL, TestRoster.PASSWORD))).isEqualTo("/admin");
    String organiserEmail = "organiser@college.test";
    String judgeEmail = "judge@college.test";
    String password = "initial-staff-password";
    var organiserForm = Map.of("role", "ORGANISER", "name", "Event Lead",
        "email", organiserEmail, "password", password);
    assertThat(location(post(admin, "/admin/staff", "/admin", organiserForm))).isEqualTo("/admin");
    assertThat(location(post(admin, "/admin/staff", "/admin", Map.of(
        "role", "JUDGE", "name", "Panel Member", "email", judgeEmail, "password", password))))
        .isEqualTo("/admin");
    assertThat(location(login(organiser, organiserEmail, password))).isEqualTo("/organiser");
    assertThat(location(login(jury, judgeEmail, password))).isEqualTo("/judge");
    assertThat(get(jury, "/organiser").statusCode()).isEqualTo(403);
    assertThat(post(organiser, "/admin/staff", "/organiser", organiserForm).statusCode()).isEqualTo(403);
    assertThat(post(organiser, "/organiser/judges", "/organiser", organiserForm).statusCode()).isEqualTo(404);

    long judge = directory.byEmail(judgeEmail).orElseThrow().id();
    String access = "/admin/staff/" + judge + "/access";
    assertThat(location(post(admin, access, "/admin", Map.of("enabled", "false")))).isEqualTo("/admin");
    assertThat(get(jury, "/judge").statusCode()).isEqualTo(403);
    assertThat(login(jury, judgeEmail, password).statusCode()).isEqualTo(422);
    assertThat(location(post(admin, access, "/admin", Map.of("enabled", "true")))).isEqualTo("/admin");
    assertThat(location(login(jury, judgeEmail, password))).isEqualTo("/judge");

    String updated = "updated-staff-password";
    assertThat(location(post(admin, "/admin/accounts/" + judge + "/password", "/admin",
        Map.of("password", updated)))).isEqualTo("/admin");
    assertThat(get(jury, "/judge").statusCode()).isEqualTo(403);
    assertThat(login(jury, judgeEmail, password).statusCode()).isEqualTo(422);
    assertThat(location(login(jury, judgeEmail, updated))).isEqualTo("/judge");
    assertThat(post(organiser, "/organiser/event/details", "/organiser/event",
        Map.of("title", "College Innovation Challenge", "venue", "Main Auditorium")).statusCode())
        .isEqualTo(303);
    assertThat(get(guest, "/hackathon").body()).contains("College Innovation Challenge", "Main Auditorium")
        .doesNotContain("Invictus Hackathon");
    String eventPage = get(organiser, "/organiser/event").body();
    var stamp = Pattern.compile("name=\"expected\" value=\"(\\d+)\"").matcher(eventPage);
    assertThat(stamp.find()).isTrue();
    assertThat(post(organiser, "/organiser/deadline", "/organiser/event",
        Map.of("expected", stamp.group(1), "when", "+300000000-01-01T10:00", "reason", "New date"))
        .statusCode()).isEqualTo(422);
  }

  private HttpClient browser() {
    return HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
  }

  private HttpResponse<String> get(HttpClient client, String path) throws Exception {
    return client.send(request(path).build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> login(HttpClient client, String email, String password) throws Exception {
    return post(client, "/login", "/login", Map.of("email", email, "password", password));
  }

  private HttpResponse<String> post(HttpClient client, String path, String source,
      Map<String, String> fields) throws Exception {
    var token = CSRF.matcher(get(client, source).body());
    assertThat(token.find()).isTrue();
    var body = new StringJoiner("&").add("_csrf=" + token.group(1));
    fields.forEach((key, value) -> body.add(key + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8)));
    return client.send(request(path).header("Content-Type", "application/x-www-form-urlencoded")
        .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build(), HttpResponse.BodyHandlers.ofString());
  }

  private String location(HttpResponse<?> response) {
    assertThat(response.statusCode()).as(response.uri().getPath()).isEqualTo(303);
    return response.headers().firstValue("Location").orElseThrow();
  }

  @Test
  void registrationCreatesCapacityAndRollsBackWhenAnOpenTeamFills() throws Exception {
    var founder = browser();
    var fields = Map.of("name", "Team Founder", "email", "new-founder@college.test",
        "password", "participant-password", "skills", "Design", "teammates", "1",
        "teamName", "Circuit Club", "track", "Hardware");
    assertThat(location(post(founder, "/register", "/register", fields))).isEqualTo("/participant");
    var account = directory.byEmail(fields.get("email")).orElseThrow();
    long team = directory.member(account.id()).teamId();
    assertThat(directory.team(team).places()).isEqualTo(1);
    assertThat(get(founder, "/teams/" + team).body()).contains("1 of 2 places filled");

    String registration = "/register?team=" + team;
    var teammate = browser();
    assertThat(get(teammate, "/teams/" + team).body()).contains("href=\"" + registration + "\"");
    assertThat(get(teammate, registration).body()).contains("selected=\"selected\"", "Circuit Club");
    assertThat(location(post(teammate, "/register", registration, Map.of(
        "name", "New Teammate", "email", "new-teammate@college.test", "password", "participant-password",
        "skills", "Java", "team", Long.toString(team))))).isEqualTo("/participant");
    assertThat(directory.folder(team).orElseThrow().hasRoom()).isFalse();

    var last = browser();
    assertThat(post(last, "/register", "/register", Map.of("name", "Late Teammate",
        "email", "late-teammate@college.test", "password", "participant-password",
        "skills", "Java", "team", Long.toString(team))).statusCode()).isEqualTo(422);
    assertThat(directory.byEmail("late-teammate@college.test")).isEmpty();
  }

  @Test
  void concurrentJoinsCannotOverbookTheFourthSeat() throws Exception {
    var founder = participant("Founder");
    people.formTeam(founder, "Fireflies", "Mobility", "Design");
    long team = directory.member(founder.id()).teamId();
    people.join(participant("North"), team);
    people.join(participant("South"), team);
    var waitForStart = new CountDownLatch(1);
    try (var workers = Executors.newFixedThreadPool(2)) {
      var east = participant("East");
      var west = participant("West");
      var first = workers.submit(() -> claim(east, team, waitForStart));
      var second = workers.submit(() -> claim(west, team, waitForStart));
      waitForStart.countDown();
      assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder(true, false);
    }
    assertThat(directory.team(team).members()).isEqualTo(4);
  }

  private boolean claim(Participant person, long team, CountDownLatch start)
      throws InterruptedException {
    start.await();
    try {
      people.join(person, team);
      return true;
    } catch (EventRuleException full) {
      assertThat(full.getMessage()).contains("full");
      return false;
    }
  }

  private Participant participant(String name) {
    return people.register(name, name + "@invictus.test", "participant-password", "Java");
  }
}
