package ro.usv.rrm.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import ro.usv.rrm.resource.ResourceService;
import ro.usv.rrm.resource.ResourceStatus;
import ro.usv.rrm.resource.dto.ChangeResourceStatusRequest;

/**
 * TO-38: la trecerea resursei 5 (Imprimantă 3D, laboratorul 2) în Mentenanță sau Defectă, se
 * anulează doar rezervările viitoare în așteptare sau aprobate.
 */
@SpringBootTest(properties = "rrm.notifications.reminder-cron=-")
class ResourceStatusCancellationIntegrationTest {

  private static final long RESOURCE = 5;
  private static final long STUDENT = 8;

  @Autowired private JdbcTemplate jdbc;
  @Autowired private ResourceService resourceService;
  @Autowired private TransactionTemplate transaction;
  @Autowired private Clock clock;
  @MockitoBean private JavaMailSender mail;

  @AfterEach
  void cleanUp() {
    jdbc.update(
        "DELETE FROM notificare WHERE rezervare_id IN"
            + " (SELECT id FROM rezervare WHERE scop LIKE 'TO-38%')");
    jdbc.update("DELETE FROM rezervare WHERE scop LIKE 'TO-38%'");
    jdbc.update("UPDATE resursa SET stare = 'Activa' WHERE id = ?", RESOURCE);
  }

  @Test
  void changeStatus_toMaintenance_cancelsOnlyFuturePendingOrApprovedReservations() {
    OffsetDateTime now = OffsetDateTime.now(clock);
    long approved = insertReservation("Aprobata", now.plusDays(3));
    long pending = insertReservation("InAsteptareCoordonator", now.plusDays(4));
    long rejected = insertReservation("Respinsa", now.plusDays(5));
    long active = insertReservation("Activa", now.minusMinutes(30));

    var response =
        transaction.execute(status ->
            resourceService.changeStatus(
                RESOURCE,
                new ChangeResourceStatusRequest(ResourceStatus.MAINTENANCE, "Calibrare")));

    assertThat(response.rezervariAnulate()).isEqualTo(2);
    assertThat(response.resursa().stare()).isEqualTo(ResourceStatus.MAINTENANCE);
    assertThat(state(approved)).isEqualTo("Anulata");
    assertThat(state(pending)).isEqualTo("Anulata");
    assertThat(state(rejected)).isEqualTo("Respinsa");
    assertThat(state(active)).isEqualTo("Activa");
    // Studentul primește o notificare urgentă pentru fiecare rezervare anulată.
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM notificare WHERE utilizator_id = ? AND tip = 'Urgenta'"
                    + " AND rezervare_id IN (?, ?) AND mesaj LIKE '%mentenanță%Calibrare%'",
                Integer.class, STUDENT, approved, pending))
        .isEqualTo(2);
  }

  @Test
  void changeStatus_backToActive_cancelsNothing() {
    long approved = insertReservation("Aprobata", OffsetDateTime.now(clock).plusDays(3));

    var response =
        transaction.execute(status ->
            resourceService.changeStatus(
                RESOURCE, new ChangeResourceStatusRequest(ResourceStatus.ACTIVE, null)));

    assertThat(response.rezervariAnulate()).isZero();
    assertThat(state(approved)).isEqualTo("Aprobata");
  }

  private long insertReservation(String state, OffsetDateTime start) {
    return jdbc.queryForObject(
        """
        INSERT INTO rezervare (solicitant_id, resursa_id, grant_id, stare,
            start, sfarsit, ore_solicitate, scop)
        VALUES (?, ?, 2, ?, ?, ?, 1, 'TO-38 test')
        RETURNING id
        """,
        Long.class,
        STUDENT,
        RESOURCE,
        state,
        start,
        start.plusHours(1));
  }

  private String state(long reservationId) {
    return jdbc.queryForObject(
        "SELECT stare FROM rezervare WHERE id = ?", String.class, reservationId);
  }
}
