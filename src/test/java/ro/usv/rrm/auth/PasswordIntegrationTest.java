package ro.usv.rrm.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import ro.usv.rrm.auth.PasswordService.PasswordResetEmail;
import ro.usv.rrm.user.User;
import ro.usv.rrm.user.UserRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@RecordApplicationEvents
class PasswordIntegrationTest {
  private static final String EMAIL = "to104-test@student.usv.ro";
  private static final String OLD = "Parola-veche-104";
  private static final String NEW = "Parola-noua-104";

  @Autowired private MockMvc mvc;
  @Autowired private PasswordEncoder encoder;
  @Autowired private UserRepository users;
  @Autowired private ApplicationEvents events;
  @Autowired private EntityManager entityManager;
  private User user;

  @BeforeEach
  void createUser() {
    user = users.saveAndFlush(new User("Cont test TO-104", EMAIL, encoder.encode(OLD)));
  }

  @Test
  void reset_revokesSessionAndConsumesToken() throws Exception {
    var login = login(OLD).andExpect(status().isOk()).andReturn();
    final String session =
        JsonPath.read(login.getResponse().getContentAsString(), "$.tokens.accessToken");

    send("/forgot-password", "{\"email\":\"absent@student.usv.ro\"}")
        .andExpect(status().isNoContent());
    for (int i = 0; i < 2; i++) {
      send("/forgot-password", "{\"email\":\"%s\"}".formatted(EMAIL))
          .andExpect(status().isNoContent());
    }
    var messages = events.stream(PasswordResetEmail.class).toList();
    assertThat(messages).hasSize(1);
    String token = messages.getFirst().token();

    change("/reset-password", token).andExpect(status().isNoContent());
    entityManager.flush();
    entityManager.clear();
    change("/reset-password", token).andExpect(status().isBadRequest());
    mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + session))
        .andExpect(status().isUnauthorized());
    login(OLD).andExpect(status().isUnauthorized());
    login(NEW).andExpect(jsonPath("$.tokens.accessToken").isString());
  }

  @Test
  void login_temporaryPassword_requiresChangeBeforeSession() throws Exception {
    user.setPasswordChangeRequired(true);
    users.flush();
    var login =
        login(OLD)
            .andExpect(jsonPath("$.passwordChangeRequired").value(true))
            .andExpect(jsonPath("$.tokens").doesNotExist())
            .andReturn();
    String token = JsonPath.read(login.getResponse().getContentAsString(), "$.passwordChangeToken");

    change("/reset-password", token).andExpect(status().isBadRequest());
    change("/initial-password", token).andExpect(status().isNoContent());
    change("/initial-password", token).andExpect(status().isBadRequest());
    login(OLD).andExpect(status().isUnauthorized());
    login(NEW).andExpect(jsonPath("$.tokens.accessToken").isString());
  }

  private ResultActions login(String password) throws Exception {
    return send("/login", "{\"email\":\"%s\",\"parola\":\"%s\"}".formatted(EMAIL, password));
  }

  private ResultActions change(String path, String token) throws Exception {
    return send(path, "{\"token\":\"%s\",\"parola\":\"%s\"}".formatted(token, NEW));
  }

  private ResultActions send(String path, String body) throws Exception {
    return mvc.perform(
        post("/api/v1/auth" + path).contentType(MediaType.APPLICATION_JSON).content(body));
  }
}
