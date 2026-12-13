package ro.usv.rrm.grant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import ro.usv.rrm.auth.JwtService;
import ro.usv.rrm.auth.UserSession;
import ro.usv.rrm.auth.UserSessionRepository;
import ro.usv.rrm.user.UserRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class GrantAdministrationIntegrationTest {

  private static final String GRANTS = "/api/v1/grants";
  private static final ZoneId BUCHAREST = ZoneId.of("Europe/Bucharest");

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private UserRepository users;
  @Autowired private UserSessionRepository sessions;
  @Autowired private JwtService jwt;
  @Autowired private Clock clock;

  @Test
  void adminCreatesGrantAndCoordinatorCanSeeItWithExistingSession() throws Exception {
    String coordinator = token(6);
    final String admin = token(1);
    String request =
        """
        {"cod":"TEST-TO-80","coordonatorId":6,"oreAlocate":25,"dataStart":"2026-01-01",
          "dataSfarsit":"2027-01-01"}
        """;
    mvc.perform(
            post(GRANTS)
                .header("Authorization", coordinator)
                .contentType(MediaType.APPLICATION_JSON)
                .content(request))
        .andExpect(status().isForbidden());

    String json =
        mvc.perform(
                post(GRANTS)
                    .header("Authorization", admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(request))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.coordonatorId").value(6))
            .andExpect(jsonPath("$.coordonatorNume").value("Andrei Popescu"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    int id = JsonPath.read(json, "$.id");
    entityManager.clear();
    mvc.perform(get(GRANTS + "/" + id).header("Authorization", coordinator))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.cod").value("TEST-TO-80"));
  }

  @Test
  void coordinatorTransferRevokesOldRightsAndNewCoordinatorCanApprove() throws Exception {
    final String oldCoordinator = token(5);
    final String newCoordinator = token(6);
    mvc.perform(
            patch(GRANTS + "/2")
                .header("Authorization", token(1))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"coordonatorId\":6}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.coordonatorId").value(6))
        .andExpect(jsonPath("$.coordonatorNume").value("Andrei Popescu"));
    entityManager.clear();

    mvc.perform(get(GRANTS + "/2").header("Authorization", oldCoordinator))
        .andExpect(status().isForbidden());
    mvc.perform(get(GRANTS + "/2").header("Authorization", newCoordinator))
        .andExpect(status().isOk());
    mvc.perform(post("/api/v1/approvals/4/approve").header("Authorization", oldCoordinator))
        .andExpect(status().isForbidden());
    mvc.perform(post("/api/v1/approvals/4/approve").header("Authorization", newCoordinator))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.nivel").value(1));
  }

  @Test
  void memberManagementIsScopedAndRemovalPreservesReservations() throws Exception {
    final String student = token(8);
    final String coordinator = token(5);
    mvc.perform(get(GRANTS + "/2/members").header("Authorization", student))
        .andExpect(status().isForbidden());
    addMember("/2/members", student, 6).andExpect(status().isForbidden());
    addMember("/1/members", coordinator, 6).andExpect(status().isForbidden());
    mvc.perform(delete(GRANTS + "/1/members/6").header("Authorization", coordinator))
        .andExpect(status().isForbidden());
    mvc.perform(delete(GRANTS + "/2/members/6").header("Authorization", coordinator))
        .andExpect(status().isNoContent());
    addMember("/2/members", coordinator, 6)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.utilizatorId").value(6));
    addMember("/2/members", coordinator, 6).andExpect(status().isConflict());
    mvc.perform(get(GRANTS + "/2/members").header("Authorization", coordinator))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.utilizatorId == 6)]").isNotEmpty());

    mvc.perform(delete(GRANTS + "/2/members/8").header("Authorization", coordinator))
        .andExpect(status().isNoContent());
    assertThat(jdbc.queryForObject("SELECT count(*) FROM rezervare WHERE id = 4", Integer.class))
        .isEqualTo(1);
    mvc.perform(get("/api/v1/reservations/4").header("Authorization", student))
        .andExpect(status().isOk());
  }

  @Test
  void allocationCannotDropBelowUsageAndReservationMustFitGrantInRomanianTime() throws Exception {
    mvc.perform(
            patch(GRANTS + "/2")
                .header("Authorization", token(1))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"oreAlocate\":0}"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("ORE_SUB_CONSUM"));

    LocalDate day = LocalDate.now(clock.withZone(BUCHAREST)).plusDays(10);
    jdbc.update(
        "UPDATE grant_cercetare SET data_start = ?, data_sfarsit = ? WHERE id = 2", day, day);
    String student = token(8);
    var midnight = day.plusDays(1).atStartOfDay(BUCHAREST).toInstant();
    var start = midnight.minus(Duration.ofHours(1));
    reserve(student, start.toString(), midnight.plusSeconds(60).toString())
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("GRANT_INACTIV"));
    reserve(student, start.toString(), midnight.toString()).andExpect(status().isCreated());
  }

  private ResultActions addMember(String path, String token, long userId) throws Exception {
    return mvc.perform(
        post(GRANTS + path)
            .header("Authorization", token)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"utilizatorId\":%d}".formatted(userId)));
  }

  private ResultActions reserve(String token, String start, String end) throws Exception {
    String body =
        """
        {"resursaId":3,"grantId":2,"start":"%s","sfarsit":"%s","scop":"Verificare TO-80"}
        """;
    return mvc.perform(
        post("/api/v1/reservations")
            .header("Authorization", token)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body.formatted(start, end)));
  }

  private String token(long userId) {
    var now = clock.instant();
    var id = UUID.randomUUID();
    sessions.save(new UserSession(users.getReferenceById(userId), id, now, now.plusSeconds(3600)));
    return "Bearer " + jwt.issueAccessToken(userId, id).value();
  }
}
