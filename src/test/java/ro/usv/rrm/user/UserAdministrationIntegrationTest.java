package ro.usv.rrm.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import ro.usv.rrm.auth.JwtService;
import ro.usv.rrm.auth.UserSession;
import ro.usv.rrm.auth.UserSessionRepository;

@SpringBootTest
@AutoConfigureMockMvc
class UserAdministrationIntegrationTest {

  private static final String USERS = "/api/v1/users";
  private static final String STUDENT =
      """
      {"rol":"Student","tipScop":"Global"}
      """;
  private final List<Long> sessionIds = new ArrayList<>();
  private final String email = "to78-" + UUID.randomUUID() + "@student.usv.ro";

  @Autowired private JdbcTemplate jdbc;
  @Autowired private MockMvc mvc;
  @Autowired private UserRepository users;
  @Autowired private UserSessionRepository sessions;
  @Autowired private JwtService jwt;
  @Autowired private Clock clock;
  @MockitoBean private JavaMailSender mail;

  @AfterEach
  void cleanUp() {
    sessions.deleteAllById(sessionIds);
    jdbc.update("DELETE FROM utilizator WHERE email = ?", email);
  }

  @Test
  void studentCannotUseAdministrationEndpoints() throws Exception {
    String student = authorization(8);
    mvc.perform(
            post(USERS)
                .header("Authorization", student)
                .contentType(MediaType.APPLICATION_JSON)
                .content(invitation(email)))
        .andExpect(status().isForbidden());
    mvc.perform(
            patch(USERS + "/8")
                .header("Authorization", student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"activ\":false}"))
        .andExpect(status().isForbidden());
    mvc.perform(
            put(USERS + "/8/roles")
                .header("Authorization", student)
                .contentType(MediaType.APPLICATION_JSON)
                .content("[" + STUDENT + "]"))
        .andExpect(status().isForbidden());
  }

  @Test
  void invitationSendsWorkingPasswordAndRoleChangeAndRevocationApplyImmediately() throws Exception {
    String admin = authorization(1);
    String response =
        mvc.perform(
                post(USERS)
                    .header("Authorization", admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(invitation(" " + email.toUpperCase(java.util.Locale.ROOT) + " ")))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.email").value(email))
            .andExpect(jsonPath("$.parola").doesNotExist())
            .andReturn()
            .getResponse()
            .getContentAsString();
    int id = JsonPath.read(response, "$.id");

    var sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
    verify(mail).send(sent.capture());
    assertThat(sent.getValue().getTo()).containsExactly(email);
    String password =
        sent.getValue()
            .getText()
            .lines()
            .filter(line -> line.matches("[A-Za-z0-9_-]{32}"))
            .findFirst()
            .orElseThrow();

    String challenge =
        login(password)
            .andExpect(jsonPath("$.passwordChangeRequired").value(true))
            .andExpect(jsonPath("$.tokens").doesNotExist())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String passwordToken = JsonPath.read(challenge, "$.passwordChangeToken");
    String newPassword = "Parola-noua-din-invitatie";
    mvc.perform(
            post("/api/v1/auth/initial-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"token\":\"%s\",\"parola\":\"%s\"}".formatted(passwordToken, newPassword)))
        .andExpect(status().isNoContent());

    String login = login(newPassword).andReturn().getResponse().getContentAsString();
    String invited = "Bearer " + JsonPath.read(login, "$.tokens.accessToken");
    final String secondSession = authorization(id);
    mvc.perform(get("/api/v1/approvals").header("Authorization", invited))
        .andExpect(status().isForbidden());

    String roles =
        """
        [{"rol":"CoordonatorGrant","tipScop":"Grant","scopId":2}]
        """;
    replaceRoles(admin, id, roles).andExpect(status().isOk());
    replaceRoles(admin, id, roles).andExpect(status().isOk());
    mvc.perform(get("/api/v1/approvals").header("Authorization", invited))
        .andExpect(status().isOk());

    mvc.perform(
            patch(USERS + "/" + id)
                .header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"activ\":false}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.activ").value(false));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM sesiune WHERE utilizator_id = ? AND NOT revocata",
                Integer.class,
                id))
        .isZero();
    for (String token : List.of(invited, secondSession)) {
      mvc.perform(get("/api/v1/auth/me").header("Authorization", token))
          .andExpect(status().isUnauthorized());
    }
  }

  private ResultActions login(String password) throws Exception {
    return mvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"parola\":\"%s\"}".formatted(email, password)))
        .andExpect(status().isOk());
  }

  @Test
  void rejectsInvalidScopesDuplicateEmailAndSelfLockout() throws Exception {
    String admin = authorization(1);
    mvc.perform(
            post(USERS)
                .header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(invitation(" ADMIN@USV.RO ")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("EMAIL_EXISTENT"));
    replaceRoles(
            admin,
            8,
            """
            [{"rol":"CoordonatorGrant","tipScop":"Grant","scopId":999999}]
            """)
        .andExpect(status().isBadRequest());
    replaceRoles(
            admin,
            8,
            """
            [{"rol":"ResponsabilLaborator","tipScop":"Laborator","scopId":999999}]
            """)
        .andExpect(status().isBadRequest());
    replaceRoles(admin, 1, "[" + STUDENT + "]").andExpect(status().isConflict());
    mvc.perform(
            patch(USERS + "/1")
                .header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"activ\":false}"))
        .andExpect(status().isConflict());
  }

  private ResultActions replaceRoles(String token, long id, String roles) throws Exception {
    return mvc.perform(
        put(USERS + "/" + id + "/roles")
            .header("Authorization", token)
            .contentType(MediaType.APPLICATION_JSON)
            .content(roles));
  }

  private String authorization(long userId) {
    var now = clock.instant();
    var tokenId = UUID.randomUUID();
    var user = users.getReferenceById(userId);
    var session = sessions.save(new UserSession(user, tokenId, now, now.plus(Duration.ofHours(1))));
    sessionIds.add(session.getId());
    return "Bearer " + jwt.issueAccessToken(userId, tokenId).value();
  }

  private static String invitation(String address) {
    return "{\"nume\":\"Utilizator test TO-78\",\"email\":\"%s\",\"roluri\":[%s]}"
        .formatted(address, STUDENT);
  }
}
