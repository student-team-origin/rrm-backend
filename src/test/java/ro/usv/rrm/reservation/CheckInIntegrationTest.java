package ro.usv.rrm.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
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

/**
 * Check-in-ul și anularea automată (TO-7) pe baza de date reală. Job-urile programate sunt
 * oprite, ca anularea automată să ruleze doar când o apelează testul.
 */
@SpringBootTest(
    properties = {"rrm.notifications.reminder-cron=-", "rrm.check-in.auto-cancel-cron=-"})
@AutoConfigureMockMvc
class CheckInIntegrationTest {

  private static final String API = "/api/v1";

  /** Utilizatorul 8 din datele de test (V2__date_test.sql), student pe grantul 2. */
  private static final String STUDENT = "stefan.rusu@student.usv.ro";

  @Autowired private JdbcTemplate jdbc;
  @Autowired private MockMvc mvc;
  @Autowired private ReservationService reservationService;
  @Autowired private Clock clock;
  @MockitoBean private JavaMailSender mail;

  private final List<Long> reservationIds = new ArrayList<>();

  @AfterEach
  void cleanUp() {
    for (Long id : reservationIds) {
      jdbc.update("DELETE FROM notificare WHERE rezervare_id = ?", id);
      jdbc.update("DELETE FROM rezervare WHERE id = ?", id);
    }
  }

  @Test
  void checkInInsideWindow_activatesReservation() throws Exception {
    long id = insertApproved(4, OffsetDateTime.now(clock).plusMinutes(10));

    mvc.perform(post(API + "/reservations/" + id + "/check-in").header("Authorization", bearer()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.stare").value("Activa"))
        .andExpect(jsonPath("$.dataCheckIn").isNotEmpty());

    assertThat(state(id)).isEqualTo("Activa");
    assertThat(
            jdbc.queryForObject(
                "SELECT data_check_in IS NOT NULL FROM rezervare WHERE id = ?", Boolean.class, id))
        .isTrue();
  }

  @Test
  void checkInBeforeWindow_returns409() throws Exception {
    long id = insertApproved(4, OffsetDateTime.now(clock).plusHours(1));

    mvc.perform(post(API + "/reservations/" + id + "/check-in").header("Authorization", bearer()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CHECK_IN_PREA_DEVREME"));

    assertThat(state(id)).isEqualTo("Aprobata");
  }

  @Test
  void checkInAfterWindow_returns409() throws Exception {
    long id = insertApproved(4, OffsetDateTime.now(clock).minusMinutes(40));

    mvc.perform(post(API + "/reservations/" + id + "/check-in").header("Authorization", bearer()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CHECK_IN_EXPIRAT"));
  }

  @Test
  void approvedWithoutCheckIn_isAutoCancelledAndRequesterNotified() throws Exception {
    OffsetDateTime now = OffsetDateTime.now(clock);
    long missed = insertApproved(4, now.minusMinutes(31));
    // A început acum 10 minute: fereastra de check-in este încă deschisă.
    long stillOpen = insertApproved(2, now.minusMinutes(10));

    reservationService.cancelMissedCheckIns();

    assertThat(state(missed)).isEqualTo("AnulataAutomat");
    assertThat(state(stillOpen)).isEqualTo("Aprobata");
    assertThat(
            jdbc.queryForList(
                "SELECT mesaj FROM notificare WHERE rezervare_id = ? AND utilizator_id = 8",
                String.class,
                missed))
        .singleElement()
        .asString()
        .contains("anulată automat");
    var sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
    verify(mail, atLeastOnce()).send(sent.capture());
    assertThat(sent.getAllValues())
        .anySatisfy(message -> {
          assertThat(message.getTo()).containsExactly(STUDENT);
          assertThat(message.getText()).contains("Rezervare #" + missed);
        });

    // După anulare, check-in-ul nu mai este permis, iar o a doua rulare nu mai găsește nimic.
    mvc.perform(
            post(API + "/reservations/" + missed + "/check-in").header("Authorization", bearer()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CHECK_IN_NEPERMIS"));
    assertThat(reservationService.cancelMissedCheckIns()).isZero();
  }

  /** O rezervare aprobată a utilizatorului 8, de o oră, pe resursa și cu startul date. */
  private long insertApproved(long resourceId, OffsetDateTime start) {
    Long id =
        jdbc.queryForObject(
            """
            INSERT INTO rezervare (solicitant_id, resursa_id, grant_id, stare,
                start, sfarsit, ore_solicitate, scop)
            VALUES (8, ?, 2, 'Aprobata', ?, ?, 1, 'Verificare check-in')
            RETURNING id
            """,
            Long.class,
            resourceId,
            start,
            start.plusHours(1));
    reservationIds.add(id);
    return id;
  }

  private String state(long id) {
    return jdbc.queryForObject("SELECT stare FROM rezervare WHERE id = ?", String.class, id);
  }

  private String bearer() throws Exception {
    String json =
        mvc.perform(
                post(API + "/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"%s\",\"parola\":\"parola123\"}".formatted(STUDENT)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return "Bearer " + JsonPath.read(json, "$.tokens.accessToken");
  }
}
