package college.invictus;

import static org.assertj.core.api.Assertions.*;

import college.invictus.data.Directory;
import college.invictus.domain.CampusEvent.ActivityDetails;
import college.invictus.domain.CampusEvent.Details;
import college.invictus.domain.EventRuleException;
import college.invictus.domain.Organiser;
import college.invictus.domain.Participant;
import college.invictus.service.CampusEventService;
import college.invictus.service.PeopleService;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@org.springframework.context.annotation.Import(TestRoster.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"invictus.admin-email=" + TestRoster.EMAIL,
      "invictus.admin-password=" + TestRoster.PASSWORD,
    "spring.datasource.url=jdbc:h2:mem:campusEvents",



})
class CampusEventsTest {
  private static final String MANAGE = "/organiser/events";
  private static final Pattern CSRF = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"");
  private static final DateTimeFormatter IST = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm")
      .withZone(ZoneId.of("Asia/Kolkata"));

  @Autowired CampusEventService events;
  @Autowired PeopleService people;
  @Autowired Directory accounts;
  @Autowired JdbcTemplate db;
  @Autowired Clock clock;
  @Value("${local.server.port}") int port;

  @Test
  void publishesOneLinkAndManagesSeparatePrivateRosters() throws Exception {
    var owner = browser();
    var student = browser();
    assertThat(get(student, MANAGE).statusCode()).isEqualTo(403);
    signInStaff(owner, "organiser");
    assertThat(page(owner, MANAGE)).contains("Manage campus events");

    var start = clock.instant().plus(Duration.ofDays(2));
    var form = Map.of("title", "Sports Fest", "category", "Sports", "description", "College tournament",
        "venue", "Main ground", "startsAt", IST.format(start), "endsAt", IST.format(start.plusSeconds(21600)));
    String manage = seeOther(post(owner, MANAGE, page(owner, MANAGE + "/new"), form));
    String slug = manage.substring(MANAGE.length() + 1);
    String event = "/events/" + slug;
    assertThat(page(owner, manage)).contains("Draft", "Add your first activity");
    assertThat(page(owner, manage + "/edit")).contains("Sports Fest", IST.format(start));
    assertThat(get(student, event).statusCode()).isEqualTo(404);
    assertThat(page(student, "/events")).doesNotContain("Sports Fest");
    assertThat(post(owner, manage + "/publish", page(owner, manage), Map.of()).statusCode())
        .isEqualTo(422);

    String activities = manage + "/activities";
    var cricketForm = Map.of("title", "Cricket", "description", "<script>Ground rules</script>",
        "startsAt", IST.format(start), "question", "Team name?", "capacity", "1");
    assertThat(seeOther(post(owner, activities, page(owner, activities + "/new"), cricketForm)))
        .isEqualTo(manage);
    var volleyballForm = Map.of("title", "Volleyball", "description", "Open tournament",
        "startsAt", IST.format(start.plusSeconds(7200)));
    assertThat(seeOther(post(owner, activities, page(owner, activities + "/new"), volleyballForm)))
        .isEqualTo(manage);
    assertThat(seeOther(post(owner, manage + "/publish", page(owner, manage), Map.of())))
        .isEqualTo(manage);
    assertThat(page(owner, manage)).contains("Open public event page", "View roster");
    assertThat(page(student, "/events")).contains(event, "Sports Fest");
    assertThat(page(student, event)).contains("Cricket", "Volleyball", "&lt;script&gt;Ground rules")
        .doesNotContain("<script>Ground rules");
    var eventActivities = events.publicPage(slug, null).activities();
    long cricket = eventActivities.get(0).id();
    long volleyball = eventActivities.get(1).id();
    String roster = activities + "/" + cricket + "/roster";
    assertThat(page(owner, activities + "/" + cricket + "/edit")).contains("Team name?");
    assertThat(get(student, roster + ".csv").statusCode()).isEqualTo(403);

    var secondOwner = browser();
    db.update("update account set role='ORGANISER' where email='judge2@invictus.test'");
    signInStaff(secondOwner, "judge2");
    assertThat(page(secondOwner, MANAGE)).doesNotContain("Sports Fest");
    assertThat(get(secondOwner, manage).statusCode()).isEqualTo(404);
    assertThat(get(secondOwner, roster).statusCode()).isEqualTo(404);
    var admin = browser();
    assertThat(seeOther(post(admin, "/login", page(admin, "/login"),
        Map.of("email", TestRoster.EMAIL, "password", TestRoster.PASSWORD)))).isEqualTo("/admin");
    assertThat(page(admin, MANAGE)).contains("Sports Fest");
    assertThat(page(admin, roster)).contains("Activity roster");
    assertThat(post(secondOwner, manage + "/publish", page(secondOwner, MANAGE), Map.of()).statusCode())
        .isEqualTo(404);

    // A previous hackathon can already be over when a student creates a campus account.
    db.update("update event_state set deadline=? where id=1", clock.millis() - 1);
    assertThat(page(student, "/login")).contains("href=\"/register?next=/events\"");
    String register = page(student, "/register?next=" + event);
    assertThat(register).contains("name=\"next\" value=\"" + event).doesNotContain("name=\"skills\"");
    assertThat(seeOther(post(student, "/register", register, Map.of("name", "Asha Player",
        "email", "asha@college.edu", "password", "campus-player-password", "next", event))))
        .isEqualTo(event);
    assertThat(page(student, "/participant")).contains("My registrations", "Hackathon registration has closed");
    assertThat(get(student, "/participant/pass.png").statusCode()).isEqualTo(403);
    assertThat(page(owner, "/organiser/roster.csv")).doesNotContain("asha@college.edu");
    assertThat(get(student, roster).statusCode()).isEqualTo(403);

    String cricketJoin = event + "/activities/" + cricket + "/join";
    String volleyballJoin = event + "/activities/" + volleyball + "/join";
    String volleyballWithdraw = event + "/activities/" + volleyball + "/withdraw";
    assertThat(post(student, cricketJoin, page(student, event), Map.of("question", "Team name?"))
        .statusCode()).isEqualTo(422);
    assertThat(post(student, cricketJoin, page(student, event),
        Map.of("question", "Roll number?", "answer", "A123")).statusCode()).isEqualTo(422);
    assertThat(seeOther(post(student, cricketJoin, page(student, event),
        Map.of("question", "Team name?", "answer", "=Cricket"))))
        .isEqualTo(event + "#activity-" + cricket);
    assertThat(post(student, cricketJoin, page(student, event), Map.of()).statusCode()).isEqualTo(303);
    String toggle = activities + "/" + volleyball + "/registration";
    assertThat(post(owner, toggle, page(owner, manage), Map.of("open", "false")).statusCode()).isEqualTo(303);
    assertThat(post(student, volleyballJoin, page(student, event), Map.of()).statusCode()).isEqualTo(422);
    assertThat(post(owner, toggle, page(owner, manage), Map.of("open", "true")).statusCode()).isEqualTo(303);
    assertThat(post(student, volleyballJoin, page(student, event), Map.of()).statusCode()).isEqualTo(303);
    assertThat(page(student, "/participant/events")).contains("Cricket", "Volleyball");
    assertThat(post(student, volleyballWithdraw, page(student, event), Map.of()).statusCode()).isEqualTo(303);
    assertThat(page(student, "/participant/events")).contains("Cricket").doesNotContain("Volleyball");

    var login = browser();
    assertThat(seeOther(post(login, "/login", page(login, "/login?next=" + event),
        Map.of("email", "asha@college.edu", "password", "campus-player-password", "next", event))))
        .isEqualTo(event);
    var invalidNext = page(browser(), "/login?next=//example.org");
    assertThat(invalidNext).doesNotContain("name=\"next\"", "example.org");
    assertThat(page(owner, roster)).contains("1 registered", "Asha Player", "Team name?", "=Cricket");
    assertThat(page(owner, roster + ".csv")).contains("asha@college.edu", "'=Cricket");
    assertThat(page(browser(), event)).doesNotContain("asha@college.edu", "=Cricket");
    assertThat(page(owner, activities + "/" + volleyball + "/roster")).doesNotContain("Asha Player");

    var person = accounts.byEmail("asha@college.edu").orElseThrow();
    String check = activities + "/" + cricket + "/attendance";
    assertThat(post(owner, check, page(owner, roster),
        Map.of("participant", Long.toString(person.id()), "checked", "true")).statusCode()).isEqualTo(303);
    assertThat(page(student, "/participant/events")).contains("Checked in");
    assertThat(post(student, event + "/activities/" + cricket + "/withdraw", page(student, event),
        Map.of()).statusCode()).isEqualTo(422);
    assertThat(post(owner, check, page(owner, roster),
        Map.of("participant", Long.toString(person.id()), "checked", "false")).statusCode()).isEqualTo(303);
    assertThat(page(owner, roster)).contains("0 checked in");
  }

  @Test
  void acceptsTodayInIstAndRejectsNewPastDatesWhileKeepingSavedOnes() throws Exception {
    var organiser = browser();
    signInStaff(organiser, "organiser");
    var date = LocalDate.now(clock.withZone(ZoneId.of("Asia/Kolkata")));
    String start = date + "T09:00";
    String previous = date.minusDays(1) + "T09:00";
    String form = page(organiser, MANAGE + "/new");
    assertThat(form).contains("data-min-date=\"" + date + "\"", "min=\"" + date + "T00:00\"");
    var fields = new HashMap<>(Map.of("title", "Campus Workshop", "category", "Workshop",
        "description", "On-campus workshop", "venue", "Lab", "startsAt", previous));
    assertThat(post(organiser, MANAGE, form, fields).statusCode()).isEqualTo(422);
    fields.put("startsAt", start);
    String manage = seeOther(post(organiser, MANAGE, form, fields));
    String slug = manage.substring(MANAGE.length() + 1);
    var pastInstant = LocalDateTime.parse(previous).atZone(ZoneId.of("Asia/Kolkata")).toInstant();
    db.update("update campus_event set starts_at=? where slug=?", pastInstant.toEpochMilli(), slug);
    String edit = manage + "/edit";
    fields.put("startsAt", previous);
    assertThat(post(organiser, edit, page(organiser, edit), fields).statusCode()).isEqualTo(303);
    var activity = Map.of("title", "Lab session", "description", "Practice", "startsAt", start, "opensAt", previous);
    assertThat(post(organiser, manage + "/activities", page(organiser, manage + "/activities/new"), activity)
        .statusCode()).isEqualTo(422);
  }

  @Test
  void serialisesLastSeatAndRejectsCrossEventActivityIds() throws Exception {
    var owner = (Organiser) accounts.byEmail("organiser@invictus.test").orElseThrow();
    long starts = clock.millis() + 3600000;
    var details = new Details("Tech Fest", "Tech", "Campus tech fest", "Lab", starts, null);
    String event = events.create(owner, details);
    String other = events.create(owner, details);
    events.addActivity(owner, event, new ActivityDetails("Robotics", "Final round", "", starts,
        null, null, null, 1, ""));
    events.addActivity(owner, other, new ActivityDetails("Coding", "Timed round", "", starts,
        null, null, null, null, ""));
    events.publish(owner, event);
    events.publish(owner, other);
    long activity = events.publicPage(event, null).activities().getFirst().id();
    var first = people.registerCampus("First", "first@college.edu", "first-player-password");
    var second = people.registerCampus("Second", "second@college.edu", "second-player-password");
    assertThatThrownBy(() -> events.join(first, other, activity, "", ""))
        .isInstanceOf(CampusEventService.NotFound.class);
    assertThatThrownBy(() -> events.roster(owner, other, activity))
        .isInstanceOf(CampusEventService.NotFound.class);

    var ready = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var one = pool.submit(() -> claim(first, event, activity, ready));
      var two = pool.submit(() -> claim(second, event, activity, ready));
      ready.countDown();
      assertThat(List.of(one.get(10, TimeUnit.SECONDS), two.get(10, TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder(true, false);
    }
    assertThat(events.roster(owner, event, activity).entries()).hasSize(1);
  }

  private boolean claim(Participant person, String slug, long activity, CountDownLatch ready)
      throws InterruptedException {
    ready.await();
    try {
      events.join(person, slug, activity, "", "");
      return true;
    } catch (EventRuleException full) {
      assertThat(full).hasMessageContaining("Full");
      return false;
    }
  }

  private HttpClient browser() {
    return HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
  }

  private void signInStaff(HttpClient client, String role) throws Exception {
    seeOther(post(client, "/login", page(client, "/login"),
        Map.of("email", role + "@invictus.test", "password", TestRoster.PASSWORD)));
  }

  private String page(HttpClient client, String path) throws Exception {
    var response = get(client, path);
    assertThat(response.statusCode()).as(path).isEqualTo(200);
    return response.body();
  }

  private String seeOther(HttpResponse<?> response) {
    assertThat(response.statusCode()).as(response.uri().getPath()).isEqualTo(303);
    return response.headers().firstValue("Location").orElseThrow();
  }

  private HttpResponse<String> get(HttpClient client, String path) throws Exception {
    return client.send(request(path).build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> post(HttpClient client, String path, String page, Map<String, String> form)
      throws Exception {
    var token = CSRF.matcher(page);
    assertThat(token.find()).as("CSRF token for %s", path).isTrue();
    var body = new StringJoiner("&").add("_csrf=" + token.group(1));
    form.forEach((key, value) -> body.add(key + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8)));
    return client.send(request(path).header("Content-Type", "application/x-www-form-urlencoded")
        .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
  }
}
