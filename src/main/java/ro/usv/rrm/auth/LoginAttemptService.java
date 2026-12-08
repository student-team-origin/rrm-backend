package ro.usv.rrm.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import ro.usv.rrm.common.config.LoginLimitProperties;
import ro.usv.rrm.common.error.ApiException;

/**
 * Limitează încercările de autentificare (TO-74): blochează temporar un e-mail după prea multe
 * parole greșite la rând și limitează numărul de cereri de pe același IP.
 *
 * <p>Contoarele stau în memorie: la repornirea aplicației se resetează, ceea ce e acceptabil pentru
 * o singură instanță a API-ului.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoginAttemptService {

  private final LoginLimitProperties limits;
  private final Clock clock;

  private final Map<String, Failures> failuresByEmail = new ConcurrentHashMap<>();
  private final Map<String, IpWindow> requestsByIp = new ConcurrentHashMap<>();

  /**
   * Numără cererea de pe IP-ul dat și o refuză dacă limita pe fereastră a fost depășită.
   *
   * @throws ApiException 429 {@code PREA_MULTE_INCERCARI}
   */
  public void checkIp(String ip) {
    Instant now = clock.instant();
    IpWindow window =
        requestsByIp.compute(
            ip,
            (key, current) ->
                current == null || !now.isBefore(current.start().plus(limits.ipWindow()))
                    ? new IpWindow(now, 1)
                    : new IpWindow(current.start(), current.count() + 1));
    if (window.count() > limits.maxRequestsPerIp()) {
      throw tooManyAttempts(Duration.between(now, window.start().plus(limits.ipWindow())));
    }
  }

  /**
   * Refuză autentificarea cât timp e-mailul este blocat, chiar dacă parola ar fi corectă.
   *
   * @throws ApiException 429 {@code PREA_MULTE_INCERCARI}
   */
  public void checkEmail(String email) {
    Failures failures = failuresByEmail.get(email);
    if (failures == null || failures.lockedUntil() == null) {
      return;
    }
    Instant now = clock.instant();
    if (now.isBefore(failures.lockedUntil())) {
      throw tooManyAttempts(Duration.between(now, failures.lockedUntil()));
    }
    // Blocarea a expirat: utilizatorul pornește de la zero.
    failuresByEmail.remove(email, failures);
  }

  /** Înregistrează o parolă greșită; la a {@code maxFailures}-a la rând, blochează e-mailul. */
  public void recordFailure(String email) {
    Instant now = clock.instant();
    Failures failures =
        failuresByEmail.compute(
            email,
            (key, current) -> {
              // Eșecurile vechi sau o blocare expirată nu se mai adună.
              int count = current == null || isOld(current, now) ? 1 : current.count() + 1;
              Instant lockedUntil =
                  count >= limits.maxFailures() ? now.plus(limits.lockDuration()) : null;
              return new Failures(count, now, lockedUntil);
            });
    if (failures.lockedUntil() != null && failures.count() == limits.maxFailures()) {
      log.warn("Autentificare blocată temporar după {} încercări greșite", failures.count());
    }
  }

  /** O autentificare reușită resetează contorul de eșecuri al e-mailului. */
  public void recordSuccess(String email) {
    failuresByEmail.remove(email);
  }

  /** Șterge periodic contoarele expirate, ca harta să nu crească la nesfârșit. */
  @Scheduled(fixedDelayString = "PT5M")
  void removeExpired() {
    Instant now = clock.instant();
    failuresByEmail.values().removeIf(failures -> isOld(failures, now));
    requestsByIp.values().removeIf(window -> !now.isBefore(window.start().plus(limits.ipWindow())));
  }

  private boolean isOld(Failures failures, Instant now) {
    Instant expiresAt =
        failures.lockedUntil() != null
            ? failures.lockedUntil()
            : failures.lastFailure().plus(limits.lockDuration());
    return !now.isBefore(expiresAt);
  }

  private static ApiException tooManyAttempts(Duration wait) {
    long minutes = Math.max(1, (wait.toSeconds() + 59) / 60);
    String after = minutes == 1 ? "un minut" : minutes + " minute";
    return new ApiException(
        HttpStatus.TOO_MANY_REQUESTS,
        "PREA_MULTE_INCERCARI",
        "Prea multe încercări de autentificare. Încearcă din nou peste " + after + ".");
  }

  private record Failures(int count, Instant lastFailure, Instant lockedUntil) {}

  private record IpWindow(Instant start, int count) {}
}
