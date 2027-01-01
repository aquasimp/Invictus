package college.invictus.web;

import college.invictus.domain.EventRuleException;
import college.invictus.domain.SocialIdentity;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.client.authentication.OAuth2LoginAuthenticationToken;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.oidc.authentication.OidcAuthorizationCodeAuthenticationProvider;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenDecoderFactory;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationExchange;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationResponse;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.jwt.JwtDecoderFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

@Component
public class SocialProviders {
  public record Option(String id, String label) {}

  private final Map<String, ClientRegistration> clients = new LinkedHashMap<>();
  private final DefaultOAuth2AuthorizationRequestResolver resolver =
      new DefaultOAuth2AuthorizationRequestResolver(clients::get);
  private final OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> tokens;
  private final OidcAuthorizationCodeAuthenticationProvider google;
  private final RestClient profiles;

  @Configuration(proxyBeanMethods = false)
  static class Endpoints {
    @Bean
    OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> tokenEndpoint() {
      return new RestClientAuthorizationCodeTokenResponseClient();
    }

    @Bean
    JwtDecoderFactory<ClientRegistration> idTokenDecoder() {
      return new OidcIdTokenDecoderFactory();
    }

    @Bean
    RestClient socialProfiles() {
      var factory = new SimpleClientHttpRequestFactory();
      factory.setConnectTimeout(5000);
      factory.setReadTimeout(8000);
      return RestClient.builder().requestFactory(factory).build();
    }
  }

  SocialProviders(Environment env, OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> tokens,
      JwtDecoderFactory<ClientRegistration> decoder, RestClient socialProfiles) {
    this.tokens = tokens;
    this.profiles = socialProfiles;
    var oidc = new OidcUserService();
    oidc.setRetrieveUserInfo(request -> false);
    google = new OidcAuthorizationCodeAuthenticationProvider(tokens, oidc);
    google.setJwtDecoderFactory(decoder);

    configure(env, "google", "Google", ClientRegistration.withRegistrationId("google")
        .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
        .tokenUri("https://oauth2.googleapis.com/token")
        .issuerUri("https://accounts.google.com")
        .jwkSetUri("https://www.googleapis.com/oauth2/v3/certs")
        .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
        .scope("openid", "email", "profile"));
    configure(env, "github", "GitHub", ClientRegistration.withRegistrationId("github")
        .authorizationUri("https://github.com/login/oauth/authorize")
        .tokenUri("https://github.com/login/oauth/access_token")
        .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
        .scope("user:email"));
    configure(env, "twitter", "X (Twitter)", ClientRegistration.withRegistrationId("twitter")
        .authorizationUri("https://x.com/i/oauth2/authorize")
        .tokenUri("https://api.x.com/2/oauth2/token")
        .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
        .scope("tweet.read", "users.read", "users.email"));
  }

  private void configure(Environment env, String id, String label, ClientRegistration.Builder builder) {
    String prefix = "invictus." + id + ".";
    String client = env.getRequiredProperty(prefix + "client-id").strip();
    String secret = env.getRequiredProperty(prefix + "client-secret").strip();
    if (client.isEmpty() || secret.isEmpty()) return;
    clients.put(id, builder.clientId(client).clientSecret(secret).clientName(label)
        .redirectUri(env.getRequiredProperty(prefix + "redirect-uri"))
        .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
        .clientSettings(ClientRegistration.ClientSettings.builder().requireProofKey(true).build())
        .build());
  }

  List<Option> options() {
    return clients.values().stream().map(c -> new Option(c.getRegistrationId(), c.getClientName())).toList();
  }

  OAuth2AuthorizationRequest begin(HttpServletRequest request, String id) {
    if (!clients.containsKey(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    return resolver.resolve(request, id);
  }

  SocialIdentity verify(String id, OAuth2AuthorizationRequest authorization, String code, String state) {
    var registration = clients.get(id);
    var response = OAuth2AuthorizationResponse.success(code).state(state)
        .redirectUri(authorization.getRedirectUri()).build();
    var exchange = new OAuth2AuthorizationExchange(authorization, response);
    if (id.equals("google")) {
      var login = google.authenticate(new OAuth2LoginAuthenticationToken(registration, exchange));
      var token = ((OidcUser) login.getPrincipal()).getIdToken();
      if (!Boolean.TRUE.equals(token.getEmailVerified())) throw missingEmail();
      return new SocialIdentity(id, token.getSubject(), token.getEmail(), token.getFullName());
    }
    var access = tokens.getTokenResponse(new OAuth2AuthorizationCodeGrantRequest(registration, exchange))
        .getAccessToken().getTokenValue();
    if (id.equals("github")) {
      var user = profile("https://api.github.com/user", access);
      var emails = profile("https://api.github.com/user/emails", access);
      for (var entry : emails) {
        if (entry.path("primary").asBoolean(false) && entry.path("verified").asBoolean(false))
          return new SocialIdentity(id, user.path("id").asString(""), entry.path("email").asString(""),
              user.path("name").asString(user.path("login").asString("")));
      }
      throw missingEmail();
    }
    var user = profile("https://api.x.com/2/users/me?user.fields=confirmed_email", access).path("data");
    String email = user.path("confirmed_email").asString("");
    if (email.isBlank()) throw missingEmail();
    return new SocialIdentity(id, user.path("id").asString(""), email, user.path("name").asString(""));
  }

  private JsonNode profile(String url, String access) {
    var data = profiles.get().uri(url).headers(h -> h.setBearerAuth(access))
        .retrieve().body(JsonNode.class);
    if (data == null) throw missingEmail();
    return data;
  }

  private EventRuleException missingEmail() {
    return new EventRuleException("Allow access to a verified email address or choose another sign-in method.");
  }
}
