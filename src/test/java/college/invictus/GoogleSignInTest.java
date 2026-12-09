package college.invictus;

import static org.assertj.core.api.Assertions.assertThat;

import college.invictus.data.Directory;
import college.invictus.service.PeopleService;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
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
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse;
import org.springframework.security.oauth2.core.oidc.endpoint.OidcParameterNames;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoderFactory;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.datasource.url=jdbc:h2:mem:invictusGoogle",
      "invictus.demo=true",
      "invictus.google.client-id=test-client",
      "invictus.google.client-secret=test-secret"
    })
class GoogleSignInTest {
  private static final String START = "/oauth2/authorization/google";
  private static final String CALLBACK = "/login/oauth2/code/google";
  private static final String LINK = "/login/google/confirm";
  private static final Pattern CSRF = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"");

  @Autowired PeopleService people;
  @Autowired Directory accounts;
  @Value("${local.server.port}") int port;

  @Test
  void createsParticipantAndRecognisesReturningGoogleSubject() throws Exception {
    var browser = browser();
    assertThat(get(browser, "/login").body()).contains("href=\"" + START + "\"");
    var first = callback(browser, "new-participant");
    assertThat(location(first)).endsWith("/participant");
    assertThat(get(browser, "/participant").body()).contains("Google Builder", "Participant pass");
    assertThat(accounts.byGoogleSubject("google-builder").orElseThrow().id())
        .isEqualTo(accounts.byEmail("new@example.com").orElseThrow().id());

    var returning = browser();
    assertThat(location(callback(returning, "changed-email"))).endsWith("/participant");
    assertThat(get(returning, "/participant").body()).contains("Google Builder");
    assertThat(accounts.byEmail("changed@example.com")).isEmpty();
  }

  @Test
  void requiresLocalPasswordToLinkAndPreservesTheExistingAccount() throws Exception {
    var original = people.register("Campus Builder", "existing@example.com", "builder-password", "Java");
    var browser = browser();
    assertThat(location(callback(browser, "existing-participant"))).endsWith(LINK);
    assertThat(get(browser, "/participant").statusCode()).isEqualTo(403);
    var confirm = get(browser, LINK);
    assertThat(confirm.body()).contains("Link your account", "existing@example.com");
    assertThat(post(browser, LINK, "password=builder-password").statusCode()).isEqualTo(403);

    var csrf = CSRF.matcher(confirm.body());
    assertThat(csrf.find()).isTrue();
    var wrong = post(browser, LINK, "_csrf=" + csrf.group(1) + "&password=wrong-password");
    assertThat(wrong.statusCode()).isEqualTo(422);
    assertThat(wrong.body()).contains("Link your account", "Check your email address and password.");
    assertThat(accounts.byGoogleSubject("existing-builder")).isEmpty();
    assertThat(location(post(browser, LINK, "_csrf=" + csrf.group(1) + "&password=builder-password")))
        .endsWith("/participant");
    assertThat(accounts.byGoogleSubject("existing-builder").orElseThrow().id()).isEqualTo(original.id());
    assertThat(people.signIn("existing@example.com", "builder-password").id()).isEqualTo(original.id());
  }

  @Test
  void rejectsInvalidStateUnverifiedEmailAndStaffAccountLinking() throws Exception {
    var browser = browser();
    begin(browser);
    assertThat(location(get(browser, CALLBACK + "?code=unverified&state=wrong"))).endsWith("/login");
    assertThat(get(browser, "/login").body()).contains("Google sign-in did not finish");
    assertThat(location(callback(browser, "unverified"))).endsWith("/login");
    assertThat(get(browser, "/login").body()).contains("verified email address");
    assertThat(accounts.byEmail("unverified@example.com")).isEmpty();

    assertThat(location(callback(browser, "staff"))).endsWith("/login");
    assertThat(get(browser, "/login").body()).contains("Organisers and judges sign in");
    assertThat(accounts.byGoogleSubject("google-staff")).isEmpty();
  }

  private HttpClient browser() {
    return HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
  }

  private HttpResponse<String> callback(HttpClient browser, String code) throws Exception {
    return get(browser, CALLBACK + "?code=" + code + "&state="
        + URLEncoder.encode(begin(browser), StandardCharsets.UTF_8));
  }

  private String begin(HttpClient browser) throws Exception {
    var provider = URI.create(location(get(browser, START)));
    assertThat(provider.getHost()).isEqualTo("accounts.google.com");
    assertThat(provider.getRawQuery()).contains("nonce=", "code_challenge=", "code_challenge_method=S256");
    return Pattern.compile("(?:^|&)state=([^&]+)").matcher(provider.getRawQuery()).results()
        .map(match -> URLDecoder.decode(match.group(1), StandardCharsets.UTF_8)).findFirst().orElseThrow();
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
    private record Identity(String subject, String email, boolean verified) {}

    private final Map<String, Identity> identities = Map.of(
        "new-participant", new Identity("google-builder", "new@example.com", true),
        "changed-email", new Identity("google-builder", "changed@example.com", true),
        "existing-participant", new Identity("existing-builder", "existing@example.com", true),
        "unverified", new Identity("google-unverified", "unverified@example.com", false),
        "staff", new Identity("google-staff", "organiser@invictus.test", true));
    private final Map<String, Jwt> tokens = new ConcurrentHashMap<>();

    @Bean
    OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> tokenEndpoint() {
      return grant -> {
        var exchange = grant.getAuthorizationExchange();
        String code = exchange.getAuthorizationResponse().getCode();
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

    @Bean
    JwtDecoderFactory<ClientRegistration> idTokenDecoder() {
      return registration -> tokens::remove;
    }
  }
}
