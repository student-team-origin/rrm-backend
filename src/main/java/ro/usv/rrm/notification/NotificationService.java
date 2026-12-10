package ro.usv.rrm.notification;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.usv.rrm.common.error.ApiException;
import ro.usv.rrm.reservation.Reservation;
import ro.usv.rrm.reservation.ReservationStatus;

/** Persistă notificările în tranzacția rezervării și publică cererile de livrare pe e-mail. */
@Service
@RequiredArgsConstructor
public class NotificationService {

  private final NotificationRepository repository;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  List<NotificationResponse> list(long userId, boolean unreadOnly) {
    return repository.find(userId, unreadOnly);
  }

  void markAllRead(long userId) {
    repository.markAllAsRead(userId);
  }

  void markRead(long userId, long id) {
    if (!repository.markAsRead(userId, id)) {
      throw ApiException.notFound("NOTIFICARE_INEXISTENTA", "Notificarea nu există.");
    }
  }

  /** Trimite cererea nouă coordonatorului grantului. */
  @Transactional
  public void reservationCreated(Reservation reservation, long coordinatorId) {
    notify(coordinatorId, reservation, "O cerere nouă așteaptă aprobarea ta.");
  }

  /** Informează solicitantul despre decizie și responsabilul când îi vine rândul. */
  @Transactional
  public void reservationDecided(Reservation reservation, String observation) {
    notify(
        reservation.getRequester().getId(),
        reservation,
        switch (reservation.getStatus()) {
          case PENDING_LABORATORY ->
              "Coordonatorul a aprobat cererea. Urmează aprobarea laboratorului.";
          case APPROVED -> "Rezervarea a fost aprobată.";
          case REJECTED -> "Cererea a fost respinsă." + reason(observation);
          default -> throw new IllegalArgumentException("Stare neașteptată pentru o decizie");
        });
    if (reservation.getStatus() == ReservationStatus.PENDING_LABORATORY) {
      notify(manager(reservation), reservation, "Cererea așteaptă aprobarea laboratorului.");
    }
  }

  /** Informează decidenții anteriori și aprobatorul nivelului care era în așteptare. */
  @Transactional
  public void reservationCancelled(
      Reservation reservation, ReservationStatus previous, String reason) {
    var recipients = new HashSet<>(repository.pastApprovers(reservation.getId()));
    if (previous == ReservationStatus.PENDING_COORDINATOR) {
      recipients.add(repository.coordinator(reservation.getGrantId()));
    } else if (previous == ReservationStatus.PENDING_LABORATORY) {
      recipients.add(manager(reservation));
    }
    for (long userId : recipients) {
      notify(userId, reservation, "Rezervarea a fost anulată." + reason(reason));
    }
  }

  /** Anunță solicitantul că rezervarea a fost anulată automat, fiindcă nu a făcut check-in. */
  @Transactional
  public void reservationAutoCancelled(Reservation reservation) {
    notify(
        reservation.getRequester().getId(),
        reservation,
        "Rezervarea a fost anulată automat: nu s-a făcut check-in în primele 30 de minute."
            + " Intervalul și orele grantului au fost eliberate.");
  }

  /** Creează mementourile scadente; constrângerea din DB împiedică livrarea duplicată. */
  @Transactional
  public void createDueReminders() {
    var now = OffsetDateTime.now(clock);
    repository.insertReminders(now, 60, 0, "o oră").forEach(events::publishEvent);
    repository.insertReminders(now, 1440, 60, "24 de ore").forEach(events::publishEvent);
  }

  private static long manager(Reservation reservation) {
    return reservation.getResource().getLaboratory().getResponsibleId();
  }

  private void notify(long userId, Reservation reservation, String detail) {
    String message =
        "Rezervare #%d · %s. %s"
            .formatted(reservation.getId(), reservation.getResource().getName(), detail);
    repository.insert(userId, reservation.getId(), message);
    events.publishEvent(new NotificationMail(userId, message));
  }

  private static String reason(String text) {
    return text == null || text.isBlank() ? "" : " Motiv: " + text.strip();
  }
}
