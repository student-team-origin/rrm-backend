package ro.usv.rrm.auth;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Transferă autentificarea OIDC către SPA printr-un cod legat de sesiunea browserului. */
@Component
@Profile("sso")
@RequiredArgsConstructor
public class UniversitySsoExchange {

  private static final String ATTRIBUTE = UniversitySsoExchange.class.getName();
  private static final Duration LIFETIME = Duration.ofMinutes(1);

  private final Clock clock;

  /** Înregistrează un cod aleator pentru identitatea OIDC verificată. */
  public UUID issue(HttpServletRequest request, String email) {
    UUID code = UUID.randomUUID();
    request
        .getSession()
        .setAttribute(
            ATTRIBUTE,
            new Pending(code, email, clock.instant().plus(LIFETIME), new AtomicBoolean()));
    return code;
  }

  /** Consumă codul exact o dată și închide sesiunea temporară de browser. */
  public String consume(HttpServletRequest request, UUID code) {
    var session = request.getSession(false);
    if (session == null
        || !(session.getAttribute(ATTRIBUTE) instanceof Pending pending)
        || !Objects.equals(pending.code(), code)
        || !clock.instant().isBefore(pending.expiresAt())
        || !pending.used().compareAndSet(false, true)) {
      throw UniversitySsoService.denied();
    }
    session.invalidate();
    return pending.email();
  }

  private record Pending(UUID code, String email, Instant expiresAt, AtomicBoolean used) {}
}
