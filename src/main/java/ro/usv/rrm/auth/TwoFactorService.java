package ro.usv.rrm.auth;

import dev.samstevens.totp.code.DefaultCodeGenerator;
import dev.samstevens.totp.exceptions.CodeGenerationException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ro.usv.rrm.auth.TwoFactorRepository.Challenge;
import ro.usv.rrm.auth.dto.TwoFactorVerifyRequest;
import ro.usv.rrm.common.config.RrmProperties;
import ro.usv.rrm.common.error.ApiException;
import ro.usv.rrm.user.User;
import ro.usv.rrm.user.UserRepository;

/** Provocările 2FA și dispozitivele de încredere, în tranzacțiile serviciului de autentificare. */
@Service
@RequiredArgsConstructor
class TwoFactorService {

  private static final Duration TRUST_DURATION = Duration.ofDays(5);
  private static final int TOTP_PERIOD_SECONDS = 30;
  private static final SecureRandom RANDOM = new SecureRandom();
  private static final HexFormat HEX = HexFormat.of();
  private static final DefaultCodeGenerator TOTP = new DefaultCodeGenerator();
  private static final String INVALID_CHALLENGE = "PROVOCARE_2FA_INVALIDA";
  private static final String INVALID_CHALLENGE_MESSAGE =
      "Provocarea de autentificare nu este disponibilă. Autentifică-te din nou.";

  private final TwoFactorRepository repository;
  private final UserRepository userRepository;
  private final JwtService jwtService;
  private final RrmProperties properties;
  private final TwoFactorMailer mailer;
  private final Clock clock;

  boolean isTrusted(User user, String token) {
    return token != null
        && !token.isBlank()
        && repository.isTrusted(hash(token), user.getId(), clock.instant());
  }

  String createChallenge(User user) {
    Instant now = clock.instant();
    String challenge = jwtService.issueTwoFactorChallenge(user.getId());
    repository.createChallenge(
        hash(challenge), user.getId(), now, now.plus(properties.auth().twoFactorChallengeTtl()));
    return challenge;
  }

  void sendEmailCode(String token) {
    Pending pending;
    try {
      pending = lockPending(token);
    } catch (ApiException exception) {
      if (exception.getStatus().value() != 401) {
        throw exception;
      }
      throw ApiException.notFound(INVALID_CHALLENGE, INVALID_CHALLENGE_MESSAGE);
    }
    // Aceeași provocare permite o singură livrare. O cerere repetată rămâne idempotentă.
    if (pending.challenge().emailCodeMac() == null) {
      String code = String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
      mailer.sendCode(pending.user().getEmail(), code);
      repository.storeEmailCode(pending.hash(), codeMac(pending.hash(), code));
    }
  }

  VerifiedFactor verify(TwoFactorVerifyRequest request) {
    Pending pending = lockPending(request.challengeId());
    String code = request.cod();
    String emailMac = pending.challenge().emailCodeMac();
    boolean emailMatches = emailMac != null && equal(emailMac, codeMac(pending.hash(), code));
    if (!emailMatches && !verifyTotp(pending.user(), code)) {
      repository.recordFailure(pending.hash());
      throw ApiException.unauthorized("COD_2FA_INVALID", "Codul de verificare nu este valid.");
    }

    repository.consumeChallenge(pending.hash());
    String deviceToken = request.tineMinteDispozitiv() ? trustDevice(pending.user()) : null;
    return new VerifiedFactor(pending.user(), deviceToken);
  }

  private Pending lockPending(String token) {
    long userId = jwtService.parseTwoFactorChallenge(token);
    User user =
        userRepository
            .findForAdministration(userId)
            .filter(candidate ->
                candidate.isActive()
                    && candidate.isTwoFactorEnabled()
                    && !candidate.isPasswordChangeRequired())
            .orElseThrow(TwoFactorService::invalid);
    String hash = hash(token);
    Challenge challenge =
        repository
            .lockChallenge(hash, userId, clock.instant())
            .orElseThrow(TwoFactorService::invalid);
    return new Pending(hash, challenge, user);
  }

  private boolean verifyTotp(User user, String code) {
    String secret = user.getTotpSecret();
    if (secret == null || secret.isBlank()) {
      return false;
    }
    long currentStep = Math.floorDiv(clock.instant().getEpochSecond(), TOTP_PERIOD_SECONDS);
    try {
      for (long step : new long[] {currentStep, currentStep - 1, currentStep + 1}) {
        if (equal(TOTP.generate(secret, step), code)) {
          return repository.consumeTotpStep(user.getId(), step, secret);
        }
      }
      return false;
    } catch (CodeGenerationException exception) {
      return false;
    }
  }

  private String trustDevice(User user) {
    byte[] bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    Instant now = clock.instant();
    repository.trustDevice(hash(token), user.getId(), now, now.plus(TRUST_DURATION));
    return token;
  }

  private String codeMac(String challengeHash, String code) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(bytes(properties.auth().jwtSecret()), mac.getAlgorithm()));
      return HEX.formatHex(mac.doFinal(bytes("rrm:2fa:email:" + challengeHash + ":" + code)));
    } catch (GeneralSecurityException exception) {
      throw new IllegalStateException("Nu s-a putut calcula amprenta codului 2FA.", exception);
    }
  }

  private static String hash(String value) {
    try {
      return HEX.formatHex(MessageDigest.getInstance("SHA-256").digest(bytes(value)));
    } catch (GeneralSecurityException exception) {
      throw new IllegalStateException("SHA-256 nu este disponibil.", exception);
    }
  }

  private static boolean equal(String expected, String actual) {
    return MessageDigest.isEqual(bytes(expected), bytes(actual));
  }

  private static byte[] bytes(String value) {
    return value.getBytes(StandardCharsets.UTF_8);
  }

  private static ApiException invalid() {
    return ApiException.unauthorized(INVALID_CHALLENGE, INVALID_CHALLENGE_MESSAGE);
  }

  private record Pending(String hash, Challenge challenge, User user) {}

  record VerifiedFactor(User user, String deviceToken) {}
}
