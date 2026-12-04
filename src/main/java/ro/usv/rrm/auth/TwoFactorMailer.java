package ro.usv.rrm.auth;

import jakarta.activation.DataHandler;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.ByteArrayDataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import ro.usv.rrm.common.config.TwoFactorMailProperties;
import ro.usv.rrm.common.error.ApiException;

/** Livrează codul 2FA folosind serverul SMTP configurat. */
@Component
@RequiredArgsConstructor
class TwoFactorMailer {

  private final ObjectProvider<JavaMailSender> senderProvider;
  private final TwoFactorMailProperties properties;

  void sendCode(String recipient, String code) {
    JavaMailSender sender = senderProvider.getIfAvailable();
    if (sender == null) {
      throw unavailable();
    }
    try {
      var message = sender.createMimeMessage();
      var helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
      helper.setFrom(properties.from(), "ResLab USV");
      helper.setTo(recipient);
      helper.setSubject("ResLab - Cod de verificare");

      var plain = new MimeBodyPart();
      plain.setText(
          "ResLab USV\n\nCodul tău de verificare:\n\n"
              + code
              + "\n\nNu transmite acest cod altcuiva.",
          StandardCharsets.UTF_8.name());
      var rich = new MimeBodyPart();
      rich.setText(HTML.replace("{{code}}", code), StandardCharsets.UTF_8.name(), "html");

      var icon = new MimeBodyPart();
      icon.setContentID("<reslab-icon>");
      icon.setDisposition(MimeBodyPart.INLINE);
      try (var stream = new ClassPathResource("mail/reslab-icon.png").getInputStream()) {
        icon.setDataHandler(new DataHandler(new ByteArrayDataSource(stream, "image/png")));
      }

      var branded = new MimeMultipart("related");
      branded.addBodyPart(rich);
      branded.addBodyPart(icon);
      var richAlternative = new MimeBodyPart();
      richAlternative.setContent(branded);

      var alternatives = new MimeMultipart("alternative");
      alternatives.addBodyPart(plain);
      alternatives.addBodyPart(richAlternative);
      message.setContent(alternatives);
      sender.send(message);
    } catch (MessagingException | IOException | MailException exception) {
      throw unavailable();
    }
  }

  private static final String HTML =
      """
      <!doctype html>
      <html lang="ro">
        <head><meta charset="utf-8"><meta name="viewport" content="width=device-width"></head>
        <body style="margin:0;background:#f3f4f6;color:#12213c;font-family:Arial,sans-serif">
          <table role="presentation" width="100%" cellspacing="0" cellpadding="0"
                 style="background:#f3f4f6">
            <tr><td align="center" style="padding:24px 12px">
              <table role="presentation" width="100%" cellspacing="0" cellpadding="0"
                     style="max-width:480px;background:#fff;border:1px solid #dcdfe5;border-radius:16px">
                <tr><td style="padding:20px 24px;background:#11213c;color:#fff;
                               border-radius:15px 15px 0 0;font-size:18px;font-weight:bold">
                  <img src="cid:reslab-icon" alt="" width="32" height="32"
                       style="vertical-align:middle;margin-right:8px">
                  ResLab USV
                </td></tr>
                <tr><td style="padding:24px">
                  <h1 style="margin:0 0 12px;font-size:24px">Verificare în doi pași</h1>
                  <p style="margin:0 0 18px;font-size:15px;line-height:1.55;color:#5d687b">
                    Codul tău de verificare pentru autentificarea în ResLab USV
                  </p>
                  <div dir="ltr" style="padding:16px;background:#e8f0fe;border-radius:10px;text-align:center;
                              color:#1d5fd8;font-size:30px;font-weight:bold;letter-spacing:5px">{{code}}</div>
                  <p style="margin:18px 0 0;font-size:14px;line-height:1.55;color:#5d687b">
                    Nu transmite acest cod altcuiva. Dacă nu ai solicitat autentificarea,
                    poți ignora acest mesaj.
                  </p>
                </td></tr>
              </table>
            </td></tr>
          </table>
        </body>
      </html>
      """;

  private static ApiException unavailable() {
    return new ApiException(
        HttpStatus.SERVICE_UNAVAILABLE,
        "EMAIL_2FA_INDISPONIBIL",
        "Codul nu a putut fi trimis pe e-mail. Încearcă din nou.");
  }
}
