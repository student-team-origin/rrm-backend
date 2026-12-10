package ro.usv.rrm.reservation;

import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ro.usv.rrm.notification.NotificationService;
import ro.usv.rrm.resource.AffectedReservations;
import ro.usv.rrm.resource.Resource;

/** Anulează rezervările viitoare când resursa trece în Mentenanță sau Defectă (TO-38). */
@Slf4j
@Service
@RequiredArgsConstructor
class ResourceUnavailableCanceller implements AffectedReservations {

  private final ReservationRepository reservationRepository;
  private final NotificationService notifications;
  private final Clock clock;

  /**
   * Rulează în tranzacția schimbării de stare: dacă ceva eșuează, nici starea resursei nu se
   * schimbă.
   */
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public int cancelFuture(Resource resource, String reason) {
    List<Reservation> reservations =
        reservationRepository.findFutureForUpdate(
            resource.getId(), ReservationStatus.CANCELLABLE, clock.instant());
    for (Reservation reservation : reservations) {
      ReservationStatus previous = reservation.getStatus();
      reservation.setStatus(ReservationStatus.CANCELLED);
      notifications.reservationCancelledByResource(reservation, previous, reason);
    }
    if (!reservations.isEmpty()) {
      log.info(
          "Resursa {} nu mai e disponibilă: {} rezervări anulate",
          resource.getId(),
          reservations.size());
    }
    return reservations.size();
  }
}
