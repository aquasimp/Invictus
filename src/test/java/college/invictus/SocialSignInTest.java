package college.invictus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import college.invictus.data.Directory;
import college.invictus.data.SeedData;
import college.invictus.service.PeopleService;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse;
import org.springframework.security.oauth2.core.oidc.endpoint.OidcParameterNames;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoderFactory;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.datasource.url=jdbc:h2:mem:invictusGoogle",
      "invictus.admin-email=" + TestRoster.EMAIL, "invictus.admin-password=" + TestRoster.PASSWORD,
      "invictus.github.client-id=github-id", "invictus.github.client-secret=github-secret",
      "invictus.twitter.client-id=twitter-id", "invictus.twitter.client-secret=twitter-secret",
      "invictus.google.client-id=test-client",
      "invictus.google.client-secret=test-secret"
    })
class SocialSignInTest {
  @Autowired MockRestServiceServer profiles;
  @Autowired JdbcTemplate db;
  @Autowired SeedData seed;
  @Autowired ProviderFixture fixture;
  @Autowired PeopleService people;
  @Autowired Directory accounts;
  @Value("${local.server.port}") int port;

  @Test
  void preservesOlderGoogleAccountsAcrossRestarts() throws Exception {
    var original = people.registerCampus("Legacy", "legacy@example.org", "legacy-password");
    db.execute("alter table account add column google_subject varchar(255)");
    db.update("update account set google_subject='legacy-id', pass_hash=null where id=?", original.id());
    seed.run();
    seed.run();
    assertThat(accounts.linkedProviders(original.id())).containsExactly("google");
    assertThat(callback(browser(), "google", "", "legacy")).isEqualTo("/participant");
  }

  @Test
  void expiresRequestsAndRecoversFromProviderFailure() throws Exception {
    var browser = browser();
    String state = begin(browser, "google", "");
    fixture.now = fixture.now.plusSeconds(601);
    assertThat(location(get(browser, "/login/oauth2/code/google?code=legacy&state=" + state))).isEqualTo("/login");
    assertThat(callback(browser, "twitter", "", "failure")).isEqualTo("/login");
    assertThat(get(browser, "/login").body()).contains("Sign-in did not finish");
  }

  @Test
  void googleRegistrationUsesVerifiedEmailAndPreservesCampusDestination() throws Exception {
    var browser = browser();
    String login = get(browser, "/login?next=/events/fest").body();
    assertThat(login).contains("Continue with Google", "Continue with GitHub", "Continue with X (Twitter)",
        "/oauth2/authorization/google?next=/events/fest").doesNotContain("test-secret");
    String signup = callback(browser, "google", "?next=/events/fest", "new-participant");
    assertThat(signup).startsWith("/register?signup=");
    String page = get(browser, signup).body();
    assertThat(page).contains("new@example.com", "Google Builder", "readonly")
        .doesNotContain("name=\"password\"", "name=\"skills\"", "Continue with Google");
    String body = "_csrf=" + field(page, "_csrf") + "&signup=" + field(page, "signup")
        + "&name=Sample&email=spoof@example.org&password=bad&next=/events/other";
    assertThat(post(browser(), "/register", body).statusCode()).isEqualTo(403);
    assertThat(location(post(browser, "/register", body))).isEqualTo("/events/fest");
    assertThat(accounts.byEmail("spoof@example.org")).isEmpty();
    var account = accounts.credentials("new@example.com").orElseThrow();
    assertThat(account.hash()).isNull();
    assertThat(accounts.member(account.account().id()).hackathonMember()).isFalse();
    assertThat(get(browser, "/account/password").body()).contains("Google linked", "Link GitHub");
    db.update("update account set session_version=5 where id=?", account.account().id());
    var returning = browser();
    assertThat(callback(returning, "google", "?next=https://example.org", "changed-email")).isEqualTo("/participant");
    assertThat(get(returning, "/participant").statusCode()).isEqualTo(200);
    assertThat(accounts.byEmail("changed@example.com")).isEmpty();
    db.update("update account set enabled=false where id=?", account.account().id());
    assertThat(callback(browser(), "google", "", "new-participant")).isEqualTo("/login");
  }

  @Test
  void githubHackathonStillRequiresValidRegistrationAndVerifiedPrimaryEmail() throws Exception {
    var browser = browser();
    github(false);
    assertThat(callback(browser, "github", "", "denied")).isEqualTo("/login");
    assertThat(get(browser, "/login").body()).contains("verified email");
    profiles.verify();
    github(true);
    assertThat(get(browser, "/register").body()).contains("hackathon=true");
    String signup = callback(browser, "github", "?hackathon=true", "builder");
    String page = get(browser, signup).body();
    assertThat(page).contains("builder@example.org", "name=\"skills\"");
    String body = "_csrf=" + field(page, "_csrf") + "&signup=" + field(page, "signup")
        + "&name=Builder&next=/events";
    assertThat(post(browser, "/register", body).statusCode()).isEqualTo(422);
    assertThat(accounts.byEmail("builder@example.org")).isEmpty();
    assertThat(location(post(browser, "/register", body + "&skills=Java"))).isEqualTo("/participant");
    var participant = accounts.byEmail("builder@example.org").orElseThrow();
    assertThat(accounts.member(participant.id()).hackathonMember()).isTrue();
    assertThat(accounts.linkedProviders(participant.id())).containsExactly("github");
    profiles.verify();
  }

  @Test
  void twitterRequiresConfirmationFromTheSignedInParticipant() throws Exception {
    var participant = people.registerCampus("Existing", "existing@example.org", "existing-password");
    var browser = browser();
    twitter("");
    assertThat(callback(browser, "twitter", "", "missing")).isEqualTo("/login");
    twitter("existing@example.org");
    assertThat(callback(browser, "twitter", "", "collision")).isEqualTo("/login");
    assertThat(accounts.linkedProviders(participant.id())).isEmpty();
    var login = get(browser, "/login").body();
    assertThat(location(post(browser, "/login", "_csrf=" + field(login, "_csrf")
        + "&email=existing@example.org&password=existing-password"))).isEqualTo("/participant");
    twitter("existing@example.org");
    String confirm = callback(browser, "twitter", "?link=true", "link");
    assertThat(confirm).startsWith("/account/password?link=");
    var page = get(browser, confirm).body();
    assertThat(page).contains("Confirm link", "existing@example.org");
    var key = "key=" + field(page, "key");
    assertThat(post(browser, "/account/link", key).statusCode()).isEqualTo(403);
    assertThat(location(post(browser, "/account/link", key + "&_csrf=" + field(page, "_csrf"))))
        .isEqualTo("/account/password");
    assertThat(accounts.linkedProviders(participant.id())).containsExactly("twitter");
    twitter("existing@example.org");
    assertThat(callback(browser(), "twitter", "?next=/events", "again")).isEqualTo("/events");
  }

  @Test
  void rejectsWrongStateProviderReplayCancelledConsentAndUnverifiedAccounts() throws Exception {
    var browser = browser();
    String state = begin(browser, "google", "");
    assertThat(location(get(browser, "/login/oauth2/code/google?code=new&state=wrong"))).isEqualTo("/login");
    assertThat(location(get(browser, "/login/oauth2/code/github?code=new&state=" + state))).isEqualTo("/login");
    String denied = "/login/oauth2/code/google?error=access_denied&state=" + state;
    assertThat(location(get(browser, denied))).isEqualTo("/login");
    assertThat(get(browser, "/login").body()).contains("Sign-in cancelled");
    assertThat(location(get(browser, "/login/oauth2/code/google?code=new&state=" + state))).isEqualTo("/login");
    assertThat(callback(browser, "google", "", "unverified")).isEqualTo("/login");
    assertThat(callback(browser, "google", "", "staff")).isEqualTo("/login");
    assertThat(get(browser, "/admin").statusCode()).isEqualTo(403);
    assertThat(get(browser, "/oauth2/authorization/other").statusCode()).isEqualTo(404);
  }

  private void github(boolean verified) {
    profiles.reset();
    profiles.expect(requestTo("https://api.github.com/user")).andRespond(withSuccess(
        "{\"id\":12345,\"name\":null,\"login\":\"builder\"}", MediaType.APPLICATION_JSON));
    profiles.expect(requestTo("https://api.github.com/user/emails")).andRespond(withSuccess("""
        [{"primary":false,"verified":true,"email":"ignored@example.org"},
         {"primary":true,"verified":%s,"email":"builder@example.org"}]
        """.formatted(verified), MediaType.APPLICATION_JSON));
  }

  private void twitter(String email) {
    profiles.reset();
    profiles.expect(requestTo("https://api.x.com/2/users/me?user.fields=confirmed_email"))
        .andExpect(header("Authorization", "Bearer fixture-token"))
        .andRespond(withSuccess("""
            {"data":{"id":"904","name":"Existing","confirmed_email":"%s"}}
            """.formatted(email), MediaType.APPLICATION_JSON));
  }

  private HttpClient browser() {
    return HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
  }

  private String begin(HttpClient browser, String provider, String query) throws Exception {
    URI url = URI.create(location(get(browser, "/oauth2/authorization/" + provider + query)));
    assertThat(url.getHost()).isEqualTo(Map.of("google", "accounts.google.com", "github", "github.com",
        "twitter", "x.com").get(provider));
    assertThat(url.getRawQuery()).contains("code_challenge=", "code_challenge_method=S256")
        .doesNotContain("-secret");
    if (provider.equals("google")) assertThat(url.getRawQuery()).contains("nonce=");
    if (provider.equals("twitter")) assertThat(url.getRawQuery()).contains("users.email");
    return Pattern.compile("(?:^|&)state=([^&]+)").matcher(url.getRawQuery()).results()
        .findFirst().orElseThrow().group(1);
  }

  private String callback(HttpClient browser, String provider, String query, String code) throws Exception {
    return location(get(browser, "/login/oauth2/code/" + provider + "?code=" + code
        + "&state=" + begin(browser, provider, query)));
  }

  private String field(String page, String name) {
    var matcher = Pattern.compile("name=\"" + name + "\" value=\"([^\"]+)\"").matcher(page);
    assertThat(matcher.find()).as(name).isTrue();
    return matcher.group(1);
  }

  private String location(HttpResponse<?> response) {
    assertThat(response.statusCode()).isIn(302, 303);
    return response.headers().firstValue("Location").orElseThrow();
  }

  private HttpResponse<String> get(HttpClient browser, String path) throws Exception {
    return browser.send(request(path).build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> post(HttpClient browser, String path, String body) throws Exception {
    return browser.send(request(path).header("Content-Type", "application/x-www-form-urlencoded")
        .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
  }

  @TestConfiguration
  static class ProviderFixture {
    volatile Instant now = Instant.now();
    @Primary @Bean Clock fixtureClock() {
      return new Clock() {
        public Instant instant() { return now; }
        public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
        public Clock withZone(java.time.ZoneId zone) { return Clock.fixed(now, zone); }
      };
    }

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    @Bean MockRestServiceServer server() { return server; }
    @Primary @Bean RestClient profiles() { return builder.build(); }

    private record Identity(String subject, String email, boolean verified) {}

    private final Map<String, Identity> identities = Map.of(
        "legacy", new Identity("legacy-id", "legacy@example.org", true),
        "new-participant", new Identity("google-builder", "new@example.com", true),
        "changed-email", new Identity("google-builder", "changed@example.com", true),
        "unverified", new Identity("google-unverified", "unverified@example.com", false),
        "staff", new Identity("google-staff", TestRoster.EMAIL, true));
    private final Map<String, Jwt> tokens = new ConcurrentHashMap<>();

    @Primary @Bean
    OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> fixtureTokens() {
      return grant -> {
        var exchange = grant.getAuthorizationExchange();
        String code = exchange.getAuthorizationResponse().getCode();
        if (code.equals("failure")) throw new OAuth2AuthorizationException(new OAuth2Error("invalid_grant"));
        if (!grant.getClientRegistration().getRegistrationId().equals("google"))
          return OAuth2AccessTokenResponse.withToken("fixture-token")
              .tokenType(OAuth2AccessToken.TokenType.BEARER).expiresIn(300).build();
        var identity = identities.get(code);
        Instant now = Instant.now();
        tokens.put(code, Jwt.withTokenValue(code)
            .header("alg", "RS256").subject(identity.subject()).issuer("https://accounts.google.com")
            .audience(java.util.List.of("test-client")).issuedAt(now).expiresAt(now.plusSeconds(300))
            .claim("nonce", exchange.getAuthorizationRequest().getAdditionalParameters().get(OidcParameterNames.NONCE))
            .claim("email", identity.email()).claim("email_verified", identity.verified())
            .claim("name", "Google Builder").build());
        return OAuth2AccessTokenResponse.withToken("test-access-token")
            .tokenType(OAuth2AccessToken.TokenType.BEARER).expiresIn(300)
            .additionalParameters(Map.of(OidcParameterNames.ID_TOKEN, code)).build();
      };
    }

    @Primary @Bean
    JwtDecoderFactory<ClientRegistration> fixtureDecoder() {
      return registration -> tokens::remove;
    }
  }
}
