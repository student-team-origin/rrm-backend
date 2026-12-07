package ro.usv.rrm.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import ro.usv.rrm.reservation.ReservationService;

@SpringBootTest(properties = "rrm.notifications.reminder-cron=-")
@AutoConfigureMockMvc
class NotificationIntegrationTest {

  private static final String API = "/api/v1";
  private static final String STUDENT = "stefan.rusu@student.usv.ro";
  private static final String COORDINATOR = "elena.marin@usv.ro";

  @Autowired private JdbcTemplate jdbc;
  @Autowired private MockMvc mvc;
  @Autowired private NotificationService notifications;
  @Autowired private TransactionTemplate transaction;
  @Autowired private ReservationService reservationService;
  @Autowired private Clock clock;
  @MockitoBean private JavaMailSender mail;

  private Long reservationId;

  @AfterEach
  void cleanUp() {
    if (reservationId != null) {
      jdbc.update("DELETE FROM notificare WHERE rezervare_id = ?", reservationId);
      jdbc.update("DELETE FROM rezervare WHERE id = ?", reservationId);
    }
  }

  @Test
  void approvalSendsEmailAndShowsUnreadNotificationOnlyToItsRecipient() throws Exception {
    insertReservation("InAsteptareCoordonator", OffsetDateTime.now(clock).plusDays(4));
    String student = bearer(STUDENT);
    String coordinator = bearer(COORDINATOR);
    mvc.perform(
            post(API + "/approvals/" + reservationId + "/approve")
                .header("Authorization", coordinator))
        .andExpect(status().isOk());

    var sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
    verify(mail, times(2)).send(sent.capture());
    assertThat(sent.getAllValues())
        .anySatisfy(message -> {
          assertThat(message.getTo()).containsExactly(STUDENT);
          assertThat(message.getText()).contains("Coordonatorul a aprobat");
        });
    assertThat(sent.getAllValues())
        .anySatisfy(message -> assertThat(message.getTo()).containsExactly("ana.rusu@usv.ro"));

    String json =
        mvc.perform(get(API + "/notifications?necitite=true").header("Authorization", student))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    var items =
        JsonPath.<java.util.List<Integer>>read(
            json, "$[?(@.rezervareId == " + reservationId + ")].id");
    assertThat(items).hasSize(1);
    String readPath = API + "/notifications/" + items.getFirst() + "/read";
    mvc.perform(patch(readPath).header("Authorization", coordinator))
        .andExpect(status().isNotFound());
    mvc.perform(patch(readPath).header("Authorization", student)).andExpect(status().isNoContent());
    mvc.perform(post(API + "/notifications/read-all").header("Authorization", student))
        .andExpect(status().isNoContent());
    mvc.perform(get(API + "/notifications?necitite=true").header("Authorization", student))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isEmpty());
  }

  @Test
  void deliveryFailureKeepsCommittedApprovalAndNotification() throws Exception {
    insertReservation("InAsteptareCoordonator", OffsetDateTime.now(clock).plusDays(4));
    doThrow(new MailSendException("SMTP indisponibil"))
        .when(mail)
        .send(any(SimpleMailMessage.class));
    mvc.perform(
            post(API + "/approvals/" + reservationId + "/approve")
                .header("Authorization", bearer(COORDINATOR)))
        .andExpect(status().isOk());
    assertThat(
            jdbc.queryForObject(
                "SELECT stare FROM rezervare WHERE id = ?", String.class, reservationId))
        .isEqualTo("InAsteptareLaborator");
    assertThat(notificationCount()).isEqualTo(2);
  }

  @Test
  void rollbackDoesNotDeliverOrPersistNotification() {
    insertReservation("InAsteptareCoordonator", OffsetDateTime.now(clock).plusDays(4));
    transaction.executeWithoutResult(status -> {
      notifications.reservationCreated(reservationService.getForUpdate(reservationId), 5L);
      assertThat(notificationCount()).isEqualTo(1);
      verifyNoInteractions(mail);
      status.setRollbackOnly();
    });
    assertThat(notificationCount()).isZero();
    verifyNoInteractions(mail);
  }

  @Test
  void remindersAreCreatedOncePerThreshold() {
    OffsetDateTime now = OffsetDateTime.now(clock);
    insertReservation("Aprobata", now.plusHours(23));
    notifications.createDueReminders();
    notifications.createDueReminders();
    jdbc.update(
        "UPDATE rezervare SET start = ?, sfarsit = ? WHERE id = ?",
        now.plusMinutes(30),
        now.plusMinutes(50),
        reservationId);
    notifications.createDueReminders();
    notifications.createDueReminders();

    assertThat(
            jdbc.queryForList(
                """
                SELECT memento_minute FROM notificare
                WHERE rezervare_id = ? ORDER BY memento_minute
                """,
                Integer.class,
                reservationId))
        .containsExactly(60, 1440);
    var sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
    verify(mail, org.mockito.Mockito.atLeast(2)).send(sent.capture());
    assertThat(
            sent.getAllValues().stream()
                .filter(
                    message -> message.getText().contains("Rezervarea #" + reservationId + " ")))
        .hasSize(2);
  }

  private void insertReservation(String state, OffsetDateTime start) {
    reservationId =
        jdbc.queryForObject(
            """
            INSERT INTO rezervare (solicitant_id, resursa_id, grant_id, stare,
                start, sfarsit, ore_solicitate, scop)
            VALUES (8, 4, 2, ?, ?, ?, 1, 'Verificare notificări')
            RETURNING id
            """,
            Long.class,
            state,
            start,
            start.plusHours(1));
  }

  private int notificationCount() {
    return jdbc.queryForObject(
        "SELECT count(*) FROM notificare WHERE rezervare_id = ?", Integer.class, reservationId);
  }

  private String bearer(String email) throws Exception {
    String json =
        mvc.perform(
                post(API + "/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"%s\",\"parola\":\"parola123\"}".formatted(email)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return "Bearer " + JsonPath.read(json, "$.tokens.accessToken");
  }
}
