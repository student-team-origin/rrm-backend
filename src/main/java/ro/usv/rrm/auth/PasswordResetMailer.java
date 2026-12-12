package ro.usv.rrm.auth;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.util.UriComponentsBuilder;
import ro.usv.rrm.auth.PasswordService.PasswordResetEmail;

@Slf4j
@Component
@EnableAsync
@RequiredArgsConstructor
class PasswordResetMailer {
  private final ObjectProvider<JavaMailSender> senders;
  private final ResetProperties properties;

  @Async
  @TransactionalEventListener
  void send(PasswordResetEmail reset) {
    var sender = senders.getIfAvailable();
    if (sender == null) {
      log.warn("Expedierea e-mailurilor de resetare nu este configurată.");
      return;
    }
    String link =
        UriComponentsBuilder.fromUriString(properties.frontendUrl())
            .pathSegment("resetare-parola")
            .fragment("token=" + reset.token())
            .build()
            .toUriString();
    var message = new SimpleMailMessage();
    message.setFrom(properties.mailFrom());
    message.setTo(reset.email());
    message.setSubject("ResLab - Resetarea parolei");
    message.setText(
        """
        Folosește acest link pentru a seta o parolă nouă în ResLab:
        %s

        Linkul poate fi folosit o singură dată și expiră în 30 de minute.
        Dacă nu ai solicitat resetarea, poți ignora acest mesaj.
        """
            .formatted(link));
    try {
      sender.send(message);
    } catch (MailException exception) {
      log.warn(
          "E-mailul de resetare nu a putut fi trimis ({})", exception.getClass().getSimpleName());
    }
  }

  @ConfigurationProperties("rrm.password-reset")
  record ResetProperties(String frontendUrl, String mailFrom) {}
}
