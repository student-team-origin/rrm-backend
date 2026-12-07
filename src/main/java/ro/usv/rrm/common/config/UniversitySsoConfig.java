package ro.usv.rrm.common.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import ro.usv.rrm.auth.UniversitySsoExchange;
import ro.usv.rrm.auth.UniversitySsoService;
import ro.usv.rrm.common.error.ApiException;

/** Sesiunea HTTP temporară este folosită doar pentru redirecționările OIDC și schimbul codului. */
@Configuration
@Profile("sso")
@RequiredArgsConstructor
class UniversitySsoConfig {

  private final RrmProperties properties;

  @Bean
  @Order(1)
  SecurityFilterChain universitySsoChain(
      HttpSecurity http,
      ClientRegistrationRepository registrations,
      UniversitySsoService sso,
      UniversitySsoExchange exchange)
      throws Exception {
    String base = properties.apiPrefix() + "/auth/sso";
    var matcher = PathPatternRequestMatcher.withDefaults();
    var start = matcher.matcher(HttpMethod.GET, base + "/start");
    var callback = matcher.matcher(HttpMethod.GET, base + "/callback");
    var redeem = matcher.matcher(HttpMethod.POST, base + "/exchange");
    var resolver = new DefaultOAuth2AuthorizationRequestResolver(registrations, base);
    resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
    return http.securityMatcher(new OrRequestMatcher(start, callback, redeem))
        // State and nonce protect the callback. Exchange requires a one-use code and its session.
        .csrf(csrf -> csrf.ignoringRequestMatchers(redeem))
        .requestCache(AbstractHttpConfigurer::disable)
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
        .securityContext(
            context -> context.securityContextRepository(new NullSecurityContextRepository()))
        .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
        .oauth2Login(login ->
            login
                .authorizationEndpoint(endpoint ->
                    endpoint.authorizationRequestResolver(
                        new OAuth2AuthorizationRequestResolver() {
                          @Override
                          public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
                            return start.matches(request)
                                ? resolver.resolve(request, "university")
                                : null;
                          }

                          @Override
                          public OAuth2AuthorizationRequest resolve(
                              HttpServletRequest request, String registrationId) {
                            return resolve(request);
                          }
                        }))
                .authorizedClientRepository(new HttpSessionOAuth2AuthorizedClientRepository())
                .redirectionEndpoint(endpoint -> endpoint.baseUri(base + "/callback"))
                .successHandler((request, response, authentication) -> {
                  try {
                    String email = sso.eligibleEmail((OidcUser) authentication.getPrincipal());
                    redirect(response, "/login?ssoCode=" + exchange.issue(request, email));
                  } catch (ApiException exception) {
                    redirect(response, "/login?ssoError=1");
                  }
                })
                .failureHandler(
                    (request, response, exception) -> redirect(response, "/login?ssoError=1")))
        .build();
  }

  private static void redirect(HttpServletResponse response, String location) {
    response.setHeader("Cache-Control", "no-store");
    response.setHeader("Referrer-Policy", "no-referrer");
    response.setHeader("Location", location);
    response.setStatus(HttpServletResponse.SC_SEE_OTHER);
  }
}
