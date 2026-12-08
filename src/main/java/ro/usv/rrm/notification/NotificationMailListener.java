package ro.usv.rrm.notification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Livrează mesajul doar după confirmarea tranzacției rezervării sau mementoului. */
@Component
@RequiredArgsConstructor
@Slf4j
class NotificationMailListener {

  private final ObjectProvider<JavaMailSender> senderProvider;
  private final NotificationRepository repository;

  private final NotificationProperties properties;

  @TransactionalEventListener
  void send(NotificationMail event) {
    try {
      var sender = senderProvider.getIfAvailable();
      if (sender == null) {
        return;
      }
      repository
          .findActiveEmail(event.userId())
          .ifPresent(recipient -> {
            var mail = new SimpleMailMessage();
            mail.setFrom(properties.mailFrom());
            mail.setTo(recipient);
            mail.setSubject("ResLab - Notificare rezervare");
            mail.setText(event.message());
            sender.send(mail);
          });
    } catch (RuntimeException exception) {
      log.warn(
          "Livrarea notificării pentru utilizatorul {} a eșuat ({})",
          event.userId(),
          exception.getClass().getSimpleName());
    }
  }
}
