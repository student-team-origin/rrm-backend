package ro.usv.rrm.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.samstevens.totp.code.DefaultCodeGenerator;
import dev.samstevens.totp.secret.DefaultSecretGenerator;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import java.time.Clock;
import java.util.Properties;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TwoFactorIntegrationTest {

  private static final String EMAIL = "admin@usv.ro";
  private static final Pattern CODE = Pattern.compile("\\b[0-9]{6}\\b");

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JwtService jwtService;
  @Autowired private Clock clock;
  @MockitoBean private JavaMailSender mailSender;

  @BeforeEach
  void enableTwoFactorForLabAccount() {
    when(mailSender.createMimeMessage())
        .thenAnswer(invocation -> new MimeMessage(Session.getInstance(new Properties())));
    jdbc.update(
        """
        UPDATE utilizator SET doi_factori_activ = TRUE, totp_secret = NULL, ultim_pas_totp = NULL
        WHERE id = 1
        """);
  }

  @Test
  void verify_validTotp_returnsStoredSessionAndRejectsReplay() throws Exception {
    String secret = new DefaultSecretGenerator().generate();
    jdbc.update("UPDATE utilizator SET totp_secret = ? WHERE id = 1", secret);
    String first = challenge();
    String second = challenge();
    assertThat(second).isNotEqualTo(first);

    String code =
        new DefaultCodeGenerator().generate(secret, clock.instant().getEpochSecond() / 30);
    String response =
        content(
            verifyCode(first, code, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deviceToken").doesNotExist()));
    var claims = jwtService.parseAccessToken(JsonPath.read(response, "$.accessToken"));
    assertThat(claims.userId()).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM sesiune WHERE jti = ?",
                Integer.class,
                claims.sessionTokenId()))
        .isEqualTo(1);
    verifyCode(first, code, false).andExpect(status().isUnauthorized());
    verifyCode(second, code, false).andExpect(status().isUnauthorized());
  }

  @Test
  void verify_validEmailCode_remembersDeviceForFiveDays() throws Exception {
    String challenge = challenge();
    requestEmail(challenge).andExpect(status().isNoContent());
    requestEmail(challenge).andExpect(status().isNoContent());
    String code = sentCode();

    String response = content(verifyCode(challenge, code, true).andExpect(status().isOk()));
    String deviceToken = JsonPath.read(response, "$.deviceToken");
    assertThat(deviceToken).isNotBlank();
    assertThat(
            jdbc.queryForObject(
                """
                SELECT count(*) FROM dispozitiv_incredere WHERE utilizator_id = 1
                  AND token_hash <> ? AND expira_la BETWEEN now() + interval '119 hours'
                    AND now() + interval '121 hours'
                """,
                Integer.class,
                deviceToken))
        .isEqualTo(1);

    login(deviceToken)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.twoFactorRequired").value(false))
        .andExpect(jsonPath("$.tokens.accessToken").isNotEmpty());
    jdbc.update(
        "UPDATE dispozitiv_incredere SET expira_la = now() - interval '1 second'"
            + " WHERE utilizator_id = 1");
    login(deviceToken)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.twoFactorRequired").value(true));
  }

  @Test
  void verify_fiveWrongCodes_invalidatesChallenge() throws Exception {
    String challenge = challenge();
    requestEmail(challenge).andExpect(status().isNoContent());
    String code = sentCode();
    String wrong = code.equals("000000") ? "000001" : "000000";
    for (int attempt = 0; attempt < 5; attempt++) {
      verifyCode(challenge, wrong, false)
          .andExpect(status().isUnauthorized())
          .andExpect(jsonPath("$.code").value("COD_2FA_INVALID"));
    }
    verifyCode(challenge, code, false)
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("PROVOCARE_2FA_INVALIDA"));
    requestEmail(challenge).andExpect(status().isNotFound());
  }

  private String sentCode() throws Exception {
    var captor = ArgumentCaptor.forClass(MimeMessage.class);
    verify(mailSender, times(1)).send(captor.capture());
    var message = captor.getValue();
    message.saveChanges();
    assertThat(message.getAllRecipients()).containsExactly(new InternetAddress(EMAIL));
    assertThat(((InternetAddress) message.getFrom()[0]).getPersonal()).isEqualTo("ResLab USV");
    assertThat(message.getSubject()).isEqualTo("ResLab - Cod de verificare");
    var alternatives = (MimeMultipart) message.getContent();
    assertThat(alternatives.getBodyPart(0).isMimeType("text/plain")).isTrue();
    String plainText = (String) alternatives.getBodyPart(0).getContent();
    var matcher = CODE.matcher(plainText);
    assertThat(matcher.find()).isTrue();
    String code = matcher.group();
    assertThat(plainText.lines()).contains(code);
    var branded = (MimeMultipart) alternatives.getBodyPart(1).getContent();
    assertThat(branded.getBodyPart(0).isMimeType("text/html")).isTrue();
    assertThat(branded.getBodyPart(1).isMimeType("image/png")).isTrue();
    assertThat(branded.getBodyPart(1).getHeader("Content-ID")).containsExactly("<reslab-icon>");
    assertThat((String) branded.getBodyPart(0).getContent())
        .contains("Verificare în doi pași", ">" + code + "</div>", "cid:reslab-icon")
        .doesNotContain("{{code}}");
    return code;
  }

  private String challenge() throws Exception {
    return JsonPath.read(
        content(
            login("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.twoFactorRequired").value(true))),
        "$.challengeId");
  }

  private ResultActions login(String deviceToken) throws Exception {
    return request(
        "/login",
        """
        {"email":"%s","parola":"parola123","deviceToken":"%s"}
        """
            .formatted(EMAIL, deviceToken));
  }

  private ResultActions requestEmail(String challenge) throws Exception {
    return request(
        "/2fa/email-code",
        """
        {"challengeId":"%s"}
        """
            .formatted(challenge));
  }

  private ResultActions verifyCode(String challenge, String code, boolean remember)
      throws Exception {
    return request(
        "/2fa/verify",
        """
        {"challengeId":"%s","cod":"%s","tineMinteDispozitiv":%s}
        """
            .formatted(challenge, code, remember));
  }

  private ResultActions request(String path, String json) throws Exception {
    return mockMvc.perform(
        post("/api/v1/auth" + path).contentType(MediaType.APPLICATION_JSON).content(json));
  }

  private static String content(ResultActions actions) throws Exception {
    return actions.andReturn().getResponse().getContentAsString();
  }
}
