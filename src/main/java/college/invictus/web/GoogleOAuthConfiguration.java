package college.invictus.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.NullSecurityContextRepository;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
class GoogleOAuthConfiguration {
  private static final String AUTHORIZE = "/oauth2/authorization/google";
  private static final String CALLBACK = "/login/oauth2/code/google";

  private final String clientId;
  private final String clientSecret;
  private final String redirectUri;

  GoogleOAuthConfiguration(
      @Value("${invictus.google.client-id}") String clientId,
      @Value("${invictus.google.client-secret}") String clientSecret,
      @Value("${invictus.google.redirect-uri}") String redirectUri) {
    this.clientId = clientId;
    this.clientSecret = clientSecret;
    this.redirectUri = redirectUri;
  }

  boolean enabled() {
    return !clientId.isBlank() && !clientSecret.isBlank();
  }

  @Bean
  SecurityFilterChain googleOAuth(HttpSecurity http, GoogleAccountController accounts) {
    // RequestBoundary and Workspace still handle app forms and sessions.
    http.securityMatcher(AUTHORIZE, CALLBACK)
        .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
        .csrf(AbstractHttpConfigurer::disable)
        .headers(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .requestCache(AbstractHttpConfigurer::disable)
        .securityContext(context -> context.securityContextRepository(new NullSecurityContextRepository()));
    if (enabled()) {
      var registration = CommonOAuth2Provider.GOOGLE.getBuilder("google")
          .clientId(clientId)
          .clientSecret(clientSecret)
          .redirectUri(redirectUri)
          .issuerUri("https://accounts.google.com")
          .clientSettings(ClientRegistration.ClientSettings.builder().requireProofKey(true).build())
          .build();
      var clients = new HttpSessionOAuth2AuthorizedClientRepository();
      var oidc = new OidcUserService();
      oidc.setRetrieveUserInfo(request -> false);
      http.oauth2Login(login -> login.loginPage("/login")
          .clientRegistrationRepository(new InMemoryClientRegistrationRepository(registration))
          .authorizedClientRepository(clients)
          .userInfoEndpoint(info -> info.oidcUserService(oidc))
          .successHandler((request, response, authentication) -> {
            // Invictus uses Google for identity and has no need for its access token.
            clients.removeAuthorizedClient("google", authentication, request, response);
            response.sendRedirect(accounts.finishSignIn(request, authentication));
          })
          .failureHandler((request, response, failure) -> response.sendRedirect(accounts.fail(
              request, "Google sign-in did not finish. Try again or use your Invictus password."))));
    }
    return http.build();
  }
}
