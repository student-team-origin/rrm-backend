package ro.usv.rrm.scheduler;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ro.usv.rrm.reservation.ReservationService;

/**
 * Anulează periodic (implicit, la fiecare minut) rezervările aprobate la care nu s-a făcut
 * check-in în primele 30 de minute de la start (TO-7). Cu {@code rrm.check-in.auto-cancel-cron=-}
 * job-ul este oprit (ex. în testele de integrare).
 */
@Component
@RequiredArgsConstructor
class CheckInScheduler {

  private final ReservationService reservationService;

  @Scheduled(cron = "${rrm.check-in.auto-cancel-cron:0 * * * * *}")
  void cancelMissedCheckIns() {
    reservationService.cancelMissedCheckIns();
  }
}
