package ro.usv.rrm.user;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import ro.usv.rrm.common.error.ApiException;

/** Expedierea invitației după confirmarea contului în baza de date. */
@Component
@RequiredArgsConstructor
@Slf4j
class UserInvitationMailer {

  private final ObjectProvider<JavaMailSender> senderProvider;
  private final InvitationProperties properties;

  void requireConfiguredSender() {
    if (senderProvider.getIfAvailable() == null) {
      throw new ApiException(
          org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
          "INVITATIE_EMAIL_INDISPONIBIL",
          "Trimiterea invitațiilor pe e-mail nu este configurată.");
    }
  }

  @TransactionalEventListener
  void send(UserInvitation invitation) {
    var message = new SimpleMailMessage();
    message.setFrom(properties.mailFrom());
    message.setTo(invitation.email());
    message.setSubject("ResLab - Invitație în aplicație");
    message.setText(
        """
        Ai fost invitat să folosești ResLab.

        Parola temporară:
        %s

        Păstrează parola confidențială.
        """
            .formatted(invitation.temporaryPassword()));
    try {
      senderProvider.getObject().send(message);
    } catch (MailException exception) {
      log.warn(
          "Invitația pentru utilizatorul {} nu a putut fi trimisă ({})",
          invitation.userId(),
          exception.getClass().getSimpleName());
    }
  }

  @ConfigurationProperties("rrm.invitations")
  record InvitationProperties(String mailFrom) {}
}
