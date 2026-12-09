package college.invictus;

import static org.assertj.core.api.Assertions.*;

import college.invictus.data.*;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayInputStream;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.*;
import java.util.zip.ZipInputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.datasource.url=jdbc:h2:mem:invictusWebFlow",
      "invictus.demo=true",
      "invictus.google.client-id=",
      "invictus.google.client-secret="
    })
class WebFlowTest {
  private static final Pattern CSRF = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"");
  private static final Pattern VERIFY_LINK = Pattern.compile("/verify\\?code=([A-Z0-9]+)");

  @Autowired Directory directory;
  @Autowired ProjectStore projects;
  @Autowired EventStore events;
  @Autowired CertificateStore certificates;

  @Value("${local.server.port}")
  int port;

  @Test
  void exercisesAllPagesRolesSecurityEscapingAndPublicationOverHttp() throws Exception {
    var cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    var client =
        HttpClient.newBuilder()
            .cookieHandler(cookies)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    var base = URI.create("http://localhost:" + port);

    // 1. Public pages
    for (String path :
        List.of(
            "/",
            "/schedule",
            "/announcements",
            "/teams",
            "/projects",
            "/leaderboard",
            "/certificates",
            "/login",
            "/register",
            "/style.css",
            "/live.js",
            "/icons.svg",
            "/mark.svg")) {
      var res = get(client, base, path);
      assertThat(res.statusCode()).as(path).isEqualTo(200);
      assertThat(res.headers().firstValue("X-Content-Type-Options")).contains("nosniff");
      assertThat(res.headers().firstValue("Content-Security-Policy")).isPresent();
    }

    assertThat(get(client, base, "/login").body())
        .contains("Continue with Google", "disabled", "Google sign-in needs server setup.")
        .doesNotContain("href=\"/oauth2/authorization/google\"");
    assertThat(get(client, base, "/verify?code=MISSING").statusCode()).isEqualTo(404);
    assertThat(get(client, base, "/verify").statusCode()).isEqualTo(404);

    // 2. Register participant, verify QR pass, contact opt-in, team formation, submission & revision
    String csrf = token(get(client, base, "/register").body());
    var reg =
        post(
            client,
            base,
            "/register",
            Map.of(
                "_csrf", csrf,
                "name", "Sora <Lin>",
                "email", "sora@invictus.test",
                "password", "strong-builder-pass",
                "skills", "Backend & <script>alert(1)</script>"));
    assertThat(reg.statusCode()).isEqualTo(303);
    assertThat(reg.headers().firstValue("Location")).contains("/participant");

    var workspace = get(client, base, "/participant");
    assertThat(workspace.statusCode()).isEqualTo(200);
    assertThat(workspace.body()).contains("Sora &lt;Lin&gt;");
    assertThat(workspace.body()).doesNotContain("<script>alert(1)</script>");
    assertThat(workspace.body()).doesNotContain("href=\"/submission\"");

    // Opt in to solo contact sharing
    var profileRes =
        post(
            client,
            base,
            "/participant/profile",
            Map.of("_csrf", token(workspace.body()), "skills", "Java, Spring", "contact", "true"));
    assertThat(profileRes.statusCode()).isEqualTo(303);

    // Verify pass PNG decodes to the participant's pass code
    var passBytes = getBytes(client, base, "/participant/pass.png");
    assertThat(passBytes.statusCode()).isEqualTo(200);
    var soraMember = directory.roster().stream().filter(m -> m.name().equals("Sora <Lin>")).findFirst().orElseThrow();
    var qrImage = ImageIO.read(new ByteArrayInputStream(passBytes.body()));
    String decodedPass =
        new QRCodeReader()
            .decode(new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(qrImage))))
            .getText();
    assertThat(decodedPass).isEqualTo(soraMember.pass());

    // Teams directory shows solo opt-in mailto links and hides opted-out emails
    var teamsPage = get(client, base, "/teams");
    assertThat(teamsPage.statusCode()).isEqualTo(200);
    assertThat(teamsPage.body()).contains("mailto:sora@invictus.test");
    assertThat(teamsPage.body()).contains("mailto:builder13@invictus.test");
    assertThat(teamsPage.body()).doesNotContain("mailto:builder15@invictus.test");
    assertThat(get(client, base, "/teams?q=Ari").body()).contains("Ari West");

    // Join and leave an open team before creating own team
    long openTeamId =
        directory.teams().stream()
            .filter(t -> !t.submitted() && t.places() > 0)
            .findFirst()
            .orElseThrow()
            .id();
    assertThat(
            post(
                    client,
                    base,
                    "/teams/join",
                    Map.of("_csrf", token(teamsPage.body()), "team", String.valueOf(openTeamId)))
                .statusCode())
        .isEqualTo(303);
    teamsPage = get(client, base, "/teams");
    assertThat(teamsPage.body()).contains("Your team", "Leave team");
    assertThat(post(client, base, "/teams/leave", Map.of("_csrf", token(teamsPage.body()))).statusCode())
        .isEqualTo(303);
    teamsPage = get(client, base, "/teams");

    // Create team and verify sidebar shows Team submission
    var createTeam =
        post(
            client,
            base,
            "/teams/create",
            Map.of(
                "_csrf", token(teamsPage.body()),
                "name", "Beacon Lab",
                "track", "Campus tools",
                "wanted", "Design"));
    assertThat(createTeam.statusCode()).isEqualTo(303);
    assertThat(get(client, base, "/participant").body()).contains("href=\"/submission\"");

    // Invalid project URL renders 422 in workspace layout
    var subPage = get(client, base, "/submission");
    assertThat(subPage.statusCode()).isEqualTo(200);
    var badSub =
        post(
            client,
            base,
            "/submission",
            Map.of(
                "_csrf", token(subPage.body()),
                "expected", "0",
                "title", "Lab Finder",
                "pitch", "Find open lab seats live.",
                "link", "http://example.org/insecure"));
    assertThat(badSub.statusCode()).isEqualTo(422);
    assertThat(badSub.body()).contains("Action needs attention", "HTTPS");

    // Submit revision 1 then revision 2
    var sub1 =
        post(
            client,
            base,
            "/submission",
            Map.of(
                "_csrf", token(subPage.body()),
                "expected", "0",
                "title", "Lab Finder",
                "pitch", "Find open lab seats live.",
                "link", "https://example.org/lab-finder"));
    assertThat(sub1.statusCode()).isEqualTo(303);

    subPage = get(client, base, "/submission");
    assertThat(subPage.body()).contains("INV-", "-R1");
    var sub2 =
        post(
            client,
            base,
            "/submission",
            Map.of(
                "_csrf", token(subPage.body()),
                "expected", "1",
                "title", "Lab Finder v2",
                "pitch", "Updated pitch with occupancy chart.",
                "link", "https://example.org/lab-finder-v2"));
    assertThat(sub2.statusCode()).isEqualTo(303);

    // Role boundaries for participant
    for (String forbidden : List.of("/organiser", "/organiser/event", "/organiser/results", "/judge")) {
      assertThat(get(client, base, forbidden).statusCode()).as(forbidden).isEqualTo(403);
    }

    // 3. Organiser checks panel coverage (waiting judge + split score), check-in, announcement, cutoff
    signInDemo(client, base, "organiser");
    var organiserHome = get(client, base, "/organiser");
    assertThat(organiserHome.statusCode()).isEqualTo(200);
    assertThat(organiserHome.body()).contains("Event &amp; deadline").contains("Results gate");

    // Check in Sora
    var checkIn =
        post(
            client,
            base,
            "/organiser/check-in",
            Map.of("_csrf", token(organiserHome.body()), "code", soraMember.pass()));
    assertThat(checkIn.statusCode()).isEqualTo(303);
    assertThat(get(client, base, "/organiser/roster.csv").body()).contains("Sora <Lin>", "Checked in");

    // Announce with HTML special chars -> escaped
    var eventPage = get(client, base, "/organiser/event");
    assertThat(eventPage.statusCode()).isEqualTo(200);
    var ann =
        post(
            client,
            base,
            "/organiser/announce",
            Map.of(
                "_csrf", token(eventPage.body()),
                "title", "Demo <Order>",
                "body", "Starts soon <script>bad()</script>"));
    assertThat(ann.statusCode()).isEqualTo(303);
    var noticesPage = get(client, base, "/announcements");
    assertThat(noticesPage.body()).contains("Demo &lt;Order&gt;");
    assertThat(noticesPage.body()).doesNotContain("<script>bad()</script>");

    // Move deadline forward slightly then close submissions
    eventPage = get(client, base, "/organiser/event");
    String expectedStamp = String.valueOf(events.event().deadline().toEpochMilli());
    String plusOneHour =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")
            .withZone(ZoneId.of("Asia/Kolkata"))
            .format(events.event().deadline().plusSeconds(3600));
    assertThat(
            post(
                    client,
                    base,
                    "/organiser/deadline",
                    Map.of(
                        "_csrf", token(eventPage.body()),
                        "expected", expectedStamp,
                        "when", plusOneHour,
                        "reason", "Extra testing window"))
                .statusCode())
        .isEqualTo(303);

    eventPage = get(client, base, "/organiser/event");
    assertThat(
            post(
                    client,
                    base,
                    "/organiser/close",
                    Map.of(
                        "_csrf", token(eventPage.body()),
                        "expected", String.valueOf(events.event().deadline().toEpochMilli()),
                        "reason", "Judging begins"))
                .statusCode())
        .isEqualTo(303);

    // Panel coverage shows waiting judges before scoring
    var readinessBefore = get(client, base, "/organiser/results");
    assertThat(readinessBefore.statusCode()).isEqualTo(200);
    assertThat(readinessBefore.body()).contains("Waiting for", "Nila Rao", "Dev Shah");

    // 4. Both judges review remaining current projects, creating a >= 20 pt split on Beacon Lab
    var beaconCurrent =
        projects.current().stream()
            .filter(p -> p.team().equals("Beacon Lab"))
            .findFirst()
            .orElseThrow();
    var beaconOld = projects.history(beaconCurrent.teamId()).getLast();

    signInDemo(client, base, "judge");
    assertThat(get(client, base, "/judge/project/not-a-number").statusCode()).isEqualTo(400);
    // Superseded revision is read-only and rejected on POST
    var oldReviewPage = get(client, base, "/judge/project/" + beaconOld.id());
    assertThat(oldReviewPage.statusCode()).isEqualTo(200);
    assertThat(oldReviewPage.body()).contains("Scoring is closed for this revision.");
    assertThat(
            post(
                    client,
                    base,
                    "/judge/project/" + beaconOld.id(),
                    Map.of(
                        "_csrf", token(get(client, base, "/judge").body()),
                        "impact", "5",
                        "execution", "5",
                        "originality", "5",
                        "feedback", "Late"))
                .statusCode())
        .isEqualTo(422);

    var queue1 = get(client, base, "/judge");
    assertThat(queue1.statusCode()).isEqualTo(200);
    var reviewPage1 = get(client, base, "/judge/project/" + beaconCurrent.id());
    assertThat(reviewPage1.statusCode()).isEqualTo(200);
    assertThat(
            post(
                    client,
                    base,
                    "/judge/project/" + beaconCurrent.id(),
                    Map.of(
                        "_csrf", token(reviewPage1.body()),
                        "impact", "9",
                        "execution", "9",
                        "originality", "9",
                        "feedback", "Strong live prototype."))
                .statusCode())
        .isEqualTo(303);

    signInDemo(client, base, "judge2");
    for (var p : projects.current()) {
      var rp = get(client, base, "/judge/project/" + p.id());
      assertThat(rp.statusCode()).isEqualTo(200);
      boolean isBeacon = p.id() == beaconCurrent.id();
      assertThat(
              post(
                      client,
                      base,
                      "/judge/project/" + p.id(),
                      Map.of(
                          "_csrf", token(rp.body()),
                          "impact", isBeacon ? "6" : "8",
                          "execution", isBeacon ? "6" : "8",
                          "originality", isBeacon ? "6" : "8",
                          "feedback", isBeacon ? "Needs deeper validation." : "Solid work."))
                  .statusCode())
          .isEqualTo(303);
    }

    // 5. Organiser sees split warning, publishes results, downloads artifacts
    signInDemo(client, base, "organiser");
    var readyPage = get(client, base, "/organiser/results");
    assertThat(readyPage.statusCode()).isEqualTo(200);
    assertThat(readyPage.body()).contains("Scores differ by at least 20 points");
    assertThat(readyPage.body()).contains("Publish final results");

    var pubRes =
        post(
            client,
            base,
            "/organiser/publish",
            Map.of("_csrf", token(readyPage.body()), "confirm", "yes"));
    assertThat(pubRes.statusCode()).isEqualTo(303);
    assertThat(pubRes.headers().firstValue("Location")).contains("/certificates");

    var certsPage = get(client, base, "/certificates");
    assertThat(certsPage.statusCode()).isEqualTo(200);
    var m = VERIFY_LINK.matcher(certsPage.body());
    assertThat(m.find()).isTrue();
    String sampleCode = m.group(1);

    assertThat(getBytes(client, base, "/certificates/" + sampleCode + ".pdf").body())
        .startsWith("%PDF-".getBytes(StandardCharsets.US_ASCII));
    var emlBytes = getBytes(client, base, "/certificates/" + sampleCode + ".eml");
    assertThat(emlBytes.statusCode()).isEqualTo(200);
    var mime = new MimeMessage(Session.getInstance(new Properties()), new ByteArrayInputStream(emlBytes.body()));
    assertThat(mime.getSubject()).isEqualTo("Your Invictus certificate");

    var zipBytes = getBytes(client, base, "/organiser/certificates.zip");
    assertThat(zipBytes.statusCode()).isEqualTo(200);
    int pdfEntries = 0;
    try (var zip = new ZipInputStream(new ByteArrayInputStream(zipBytes.body()))) {
      while (zip.getNextEntry() != null) pdfEntries++;
    }
    assertThat(pdfEntries).isEqualTo(certificates.all().size());

    // Public verification and final leaderboard
    var verifyPage = get(client, base, "/verify?code=" + sampleCode.toLowerCase(Locale.ROOT));
    assertThat(verifyPage.statusCode()).isEqualTo(200);
    assertThat(verifyPage.body()).contains("Verified", sampleCode);

    var boardPage = get(client, base, "/leaderboard");
    assertThat(boardPage.statusCode()).isEqualTo(200);
    assertThat(boardPage.body()).contains("Final results", "Beacon Lab");
    assertThat(boardPage.body()).doesNotContain("/live.js");

    // 6. Sora sees personal certificate, panel feedback, and cannot access another participant's PDF
    var loginPage = get(client, base, "/login");
    assertThat(
            post(
                    client,
                    base,
                    "/login",
                    Map.of(
                        "_csrf", token(loginPage.body()),
                        "email", "sora@invictus.test",
                        "password", "strong-builder-pass"))
                .statusCode())
        .isEqualTo(303);

    var soraCerts = get(client, base, "/certificates");
    assertThat(soraCerts.body()).contains("My certificate", "Beacon Lab", "Download PDF");
    var soraSubmission = get(client, base, "/submission");
    assertThat(soraSubmission.body()).contains("Panel feedback", "Strong live prototype.");

    String otherCode =
        certificates.all().stream()
            .filter(c -> c.person() != soraMember.id())
            .findFirst()
            .orElseThrow()
            .code();
    assertThat(getBytes(client, base, "/certificates/" + otherCode + ".pdf").statusCode())
        .isEqualTo(403);

    // Sign out works via POST /logout
    assertThat(
            post(client, base, "/logout", Map.of("_csrf", token(soraSubmission.body()))).statusCode())
        .isEqualTo(303);
    assertThat(get(client, base, "/participant").statusCode()).isEqualTo(403);
  }

  private void signInDemo(HttpClient client, URI base, String alias) throws Exception {
    var login = get(client, base, "/login");
    var res = post(client, base, "/demo", Map.of("_csrf", token(login.body()), "alias", alias));
    assertThat(res.statusCode()).isEqualTo(303);
  }

  private HttpResponse<String> get(HttpClient client, URI base, String path) throws Exception {
    return client.send(
        HttpRequest.newBuilder(base.resolve(path)).GET().build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<byte[]> getBytes(HttpClient client, URI base, String path) throws Exception {
    return client.send(
        HttpRequest.newBuilder(base.resolve(path)).GET().build(),
        HttpResponse.BodyHandlers.ofByteArray());
  }

  private HttpResponse<String> post(
      HttpClient client, URI base, String path, Map<String, String> form) throws Exception {
    var encoded = new StringJoiner("&");
    for (var entry : form.entrySet()) {
      encoded.add(
          URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8)
              + "="
              + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8));
    }
    var req =
        HttpRequest.newBuilder(base.resolve(path))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(encoded.toString()))
            .build();
    return client.send(req, HttpResponse.BodyHandlers.ofString());
  }

  private String token(String html) {
    var m = CSRF.matcher(html);
    assertThat(m.find()).as("CSRF token in page").isTrue();
    return m.group(1);
  }
}
