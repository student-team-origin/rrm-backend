package ro.usv.rrm.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.usv.rrm.auth.dto.PasswordChangeRequest;
import ro.usv.rrm.common.error.ApiException;
import ro.usv.rrm.user.User;
import ro.usv.rrm.user.UserRepository;

@Service
@RequiredArgsConstructor
public class PasswordService {
  private static final SecureRandom RANDOM = new SecureRandom();
  private static final String RESET = "RESET";
  private static final String INITIAL = "INITIAL";

  private final UserRepository users;
  private final PasswordChallengeRepository challenges;
  private final UserSessionRepository sessions;
  private final PasswordEncoder encoder;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  record PasswordResetEmail(String email, String token) {}

  /** Inițiază recuperarea pentru un cont activ, cu limită de un e-mail pe minut per cont. */
  @Transactional
  public void requestReset(String email) {
    users
        .findByEmail(User.normalizeEmail(email))
        .flatMap(user -> users.findForAdministration(user.getId()))
        .filter(User::isActive)
        .ifPresent(user -> {
          String token = issue(user, RESET, Duration.ofMinutes(30));
          if (token != null) {
            events.publishEvent(new PasswordResetEmail(user.getEmail(), token));
          }
        });
  }

  String initialChallenge(User user) {
    return issue(user, INITIAL, Duration.ofMinutes(10));
  }

  /** Schimbă parola și invalidează toate credențialele emise anterior. */
  @Transactional
  public void change(PasswordChangeRequest request, boolean initial) {
    if (request.parola().getBytes(StandardCharsets.UTF_8).length > 72) {
      throw invalid("Parola poate avea cel mult 72 de octeți.");
    }
    String hash = hash(request.token());
    String purpose = initial ? INITIAL : RESET;
    long id =
        challenges.owner(hash, purpose, clock.instant()).orElseThrow(PasswordService::invalidToken);
    User user =
        users
            .findForAdministration(id)
            .filter(User::isActive)
            .orElseThrow(PasswordService::invalidToken);
    if (challenges.owner(hash, purpose, clock.instant()).isEmpty()
        || (initial && !user.isPasswordChangeRequired())) {
      throw invalidToken();
    }
    if (encoder.matches(request.parola(), user.getPasswordHash())) {
      throw invalid("Alege o parolă diferită de cea curentă.");
    }
    user.setPasswordHash(encoder.encode(request.parola()));
    user.setPasswordChangeRequired(false);
    challenges.revokeCredentials(id);
    sessions.revokeAllByUserId(id);
  }

  private String issue(User user, String purpose, Duration ttl) {
    byte[] bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    var now = clock.instant();
    return challenges.issue(user.getId(), purpose, hash(token), now, now.plus(ttl)) ? token : null;
  }

  private static String hash(String token) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(token.getBytes(StandardCharsets.US_ASCII)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private static ApiException invalidToken() {
    return invalid("Linkul sau codul de schimbare a parolei a expirat ori a fost deja folosit.");
  }

  private static ApiException invalid(String message) {
    return new ApiException(
        org.springframework.http.HttpStatus.BAD_REQUEST, "PAROLA_INVALIDA", message);
  }
}
