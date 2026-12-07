package ro.usv.rrm.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "sso"})
@Transactional
class UniversitySsoIntegrationTest {

  private static final String EMAIL = "stefan.rusu@student.usv.ro";
  private static final String PATH = "/api/v1/auth/sso";
  private static final RSAKey KEY = signingKey();
  private static HttpServer provider;
  private static volatile String idToken;

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;

  @DynamicPropertySource
  static void oidcProvider(DynamicPropertyRegistry registry) throws IOException {
    provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    String issuer = issuer();
    provider.createContext(
        "/.well-known/openid-configuration",
        request ->
            respond(
                request,
                """
                {"issuer":"%s","authorization_endpoint":"%s/authorize","token_endpoint":"%s/token",
                 "jwks_uri":"%s/keys","subject_types_supported":["public"],"response_types_supported":["code"],
                 "id_token_signing_alg_values_supported":["RS256"]}
                """
                    .formatted(issuer, issuer, issuer, issuer)));
    provider.createContext(
        "/keys", request -> respond(request, new JWKSet(KEY.toPublicJWK()).toString()));
    provider.createContext(
        "/token",
        request ->
            respond(
                request,
                """
                {"access_token":"provider-test-token","token_type":"Bearer","expires_in":120,"id_token":"%s"}
                """
                    .formatted(idToken)));
    provider.start();
    registry.add(
        "spring.security.oauth2.client.provider.university.issuer-uri",
        UniversitySsoIntegrationTest::issuer);
    registry.add("GOOGLE_CLIENT_ID", () -> "rrm-backend");
    registry.add("GOOGLE_CLIENT_SECRET", () -> "local-sso-test");
  }

  @AfterAll
  static void stopProvider() {
    if (provider != null) {
      provider.stop(0);
    }
  }

  @BeforeEach
  void prepareLocalAccount() {
    jdbc.update("UPDATE utilizator SET doi_factori_activ = false WHERE email = ?", EMAIL);
  }

  @Test
  void existingVerifiedAccountGetsLocalSessionAndCodeIsSingleUse() throws Exception {
    var started = begin();
    String location = callback(started, EMAIL, true);
    assertThat(location).startsWith("/login?ssoCode=").doesNotContain("accessToken");
    String code = query(location, "ssoCode");
    redeem(code, new MockHttpSession()).andExpect(status().isUnauthorized());
    String response =
        redeem(code, started.session())
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String jwt = JsonPath.read(response, "$.tokens.accessToken");
    mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + jwt))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value(EMAIL));
    redeem(code, null).andExpect(status().isUnauthorized());
  }

  @Test
  void localTwoFactorIsStillRequired() throws Exception {
    jdbc.update("UPDATE utilizator SET doi_factori_activ = true WHERE email = ?", EMAIL);
    var started = begin();
    String code = query(callback(started, EMAIL, true), "ssoCode");
    redeem(code, started.session())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.twoFactorRequired").value(true))
        .andExpect(jsonPath("$.challengeId").isNotEmpty())
        .andExpect(jsonPath("$.tokens").doesNotExist());
  }

  @Test
  void callbackRejectsUnverifiedEmailUnknownAccountAndUnlistedDomain() throws Exception {
    assertThat(callback(begin(), EMAIL, false)).isEqualTo("/login?ssoError=1");
    assertThat(callback(begin(), EMAIL, true, null)).isEqualTo("/login?ssoError=1");
    assertThat(callback(begin(), "unknown@usm.ro", true)).isEqualTo("/login?ssoError=1");
    assertThat(callback(begin(), "someone@other.example", true)).isEqualTo("/login?ssoError=1");
  }

  @Test
  void callbackRejectsMismatchedState() throws Exception {
    var started = begin();
    mvc.perform(
            get(PATH + "/callback")
                .session(started.session())
                .param("code", "test")
                .param("state", "unrelated"))
        .andExpect(status().isSeeOther())
        .andExpect(header().string("Location", "/login?ssoError=1"));
  }

  private Started begin() throws Exception {
    var result = mvc.perform(get(PATH + "/start")).andExpect(status().isFound()).andReturn();
    String url = result.getResponse().getHeader("Location");
    assertThat(url).startsWith(issuer() + "/authorize?");
    assertThat(query(url, "code_challenge_method")).isEqualTo("S256");
    return new Started(
        (MockHttpSession) result.getRequest().getSession(false),
        query(url, "state"),
        query(url, "nonce"));
  }

  private String callback(Started started, String email, boolean verified) throws Exception {
    return callback(started, email, verified, email.substring(email.indexOf('@') + 1));
  }

  private String callback(Started started, String email, boolean verified, String hostedDomain)
      throws Exception {
    Instant now = Instant.now();
    var claims =
        new JWTClaimsSet.Builder()
            .issuer(issuer())
            .subject("test-user")
            .audience("rrm-backend")
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plusSeconds(120)))
            .claim("nonce", started.nonce())
            .claim("email", email)
            .claim("email_verified", verified)
            .claim("hd", hostedDomain)
            .build();
    var jwt =
        new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.RS256)
                .keyID(KEY.getKeyID())
                .type(JOSEObjectType.JWT)
                .build(),
            claims);
    jwt.sign(new RSASSASigner(KEY));
    idToken = jwt.serialize();
    return mvc.perform(
            get(PATH + "/callback")
                .session(started.session())
                .param("code", "test")
                .param("state", started.state()))
        .andExpect(status().isSeeOther())
        .andReturn()
        .getResponse()
        .getHeader("Location");
  }

  private ResultActions redeem(String code, MockHttpSession session) throws Exception {
    var request =
        post(PATH + "/exchange")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"code\":\"" + code + "\"}");
    return mvc.perform(session == null ? request : request.session(session));
  }

  private static String query(String url, String key) {
    String value = UriComponentsBuilder.fromUriString(url).build().getQueryParams().getFirst(key);
    return value == null ? null : UriUtils.decode(value, StandardCharsets.UTF_8);
  }

  private static String issuer() {
    return "http://127.0.0.1:" + provider.getAddress().getPort();
  }

  private static RSAKey signingKey() {
    try {
      return new RSAKeyGenerator(2048).keyID("test").generate();
    } catch (JOSEException exception) {
      throw new IllegalStateException(exception);
    }
  }

  private static void respond(HttpExchange request, String payload) throws IOException {
    byte[] body = payload.getBytes(StandardCharsets.UTF_8);
    try (request) {
      request.getResponseHeaders().set("Content-Type", "application/json");
      request.sendResponseHeaders(200, body.length);
      request.getResponseBody().write(body);
    }
  }

  private record Started(MockHttpSession session, String state, String nonce) {}
}
