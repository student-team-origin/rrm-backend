package ro.usv.rrm.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Verifică periodic scadența mementourilor. */
@Configuration
@EnableScheduling
@RequiredArgsConstructor
class ReminderScheduler {

  private final NotificationService notifications;

  @Scheduled(cron = "${rrm.notifications.reminder-cron:0 * * * * *}")
  void sendDueReminders() {
    notifications.createDueReminders();
  }
}
