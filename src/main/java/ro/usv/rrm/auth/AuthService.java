package ro.usv.rrm.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.usv.rrm.auth.JwtService.IssuedToken;
import ro.usv.rrm.auth.dto.AuthTokens;
import ro.usv.rrm.auth.dto.LoginRequest;
import ro.usv.rrm.auth.dto.LoginResponse;
import ro.usv.rrm.auth.dto.TwoFactorVerifyRequest;
import ro.usv.rrm.common.config.RrmProperties;
import ro.usv.rrm.common.error.ApiException;
import ro.usv.rrm.user.User;
import ro.usv.rrm.user.UserRepository;

/** Autentificarea cu e-mail și parolă: verificarea credențialelor și deschiderea sesiunii. */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

  /**
   * Hash BCrypt al unei valori aleatoare, comparat când e-mailul nu există, ca răspunsul să dureze
   * la fel ca pentru o parolă greșită și să nu dezvăluie ce adrese au cont.
   */
  private static final String DUMMY_PASSWORD_HASH =
      "$2a$10$0cuZW3a1Dkm7bKAvaTE.TOi0slMBxyyy6f9YlUrb1GlM9CtOa8NrS";

  private final UserRepository userRepository;
  private final UserSessionRepository sessionRepository;
  private final PasswordEncoder passwordEncoder;
  private final JwtService jwtService;
  private final RrmProperties properties;
  private final Clock clock;
  private final TwoFactorService twoFactorService;
  private final LoginAttemptService loginAttempts;
  private final PasswordService passwords;

  /**
   * Verifică e-mailul și parola. Dacă utilizatorul are 2FA activ, întoarce o provocare 2FA; altfel
   * deschide o sesiune și întoarce tokenul de acces.
   *
   * @param clientIp adresa IP de la care vine cererea, pentru limita pe IP (TO-74)
   * @throws ApiException 401 {@code CREDENTIALE_INVALIDE} pentru e-mail inexistent sau parolă
   *     greșită (același mesaj în ambele cazuri); 401 {@code CONT_DEZACTIVAT} pentru un cont
   *     dezactivat; 429 {@code PREA_MULTE_INCERCARI} cât timp e-mailul sau IP-ul este blocat
   */
  @Transactional
  public LoginResponse login(LoginRequest request, String clientIp) {
    String email = User.normalizeEmail(request.email());
    loginAttempts.checkIp(clientIp);
    loginAttempts.checkEmail(email);
    User user = userRepository.lockByEmail(email).orElse(null);
    String hash = user != null ? user.getPasswordHash() : DUMMY_PASSWORD_HASH;
    if (!passwordEncoder.matches(request.parola(), hash) || user == null) {
      // Fără e-mailul introdus: ar fi date personale în loguri și text controlat de atacator.
      log.info("Autentificare eșuată (utilizator {})", user != null ? user.getId() : "necunoscut");
      // Se numără și e-mailurile fără cont, ca răspunsul să nu arate ce adrese există.
      loginAttempts.recordFailure(email);
      throw ApiException.unauthorized("CREDENTIALE_INVALIDE", "E-mail sau parolă incorecte.");
    }
    loginAttempts.recordSuccess(email);
    if (!user.isActive()) {
      throw ApiException.unauthorized(
          "CONT_DEZACTIVAT", "Contul este dezactivat. Contactează administratorul.");
    }

    if (user.isPasswordChangeRequired()) {
      return LoginResponse.initialPassword(passwords.initialChallenge(user));
    }
    if (user.isTwoFactorEnabled() && !twoFactorService.isTrusted(user, request.deviceToken())) {
      return LoginResponse.twoFactorChallenge(twoFactorService.createChallenge(user));
    }
    return LoginResponse.authenticated(openSession(user));
  }

  /** Trimite un cod de șase cifre la adresa asociată provocării. */
  @Transactional
  public void sendTwoFactorEmail(String challengeId) {
    twoFactorService.sendEmailCode(challengeId);
  }

  /** Consumă provocarea și deschide sesiunea. Eșecurile de verificare se păstrează în DB. */
  @Transactional(noRollbackFor = ApiException.class)
  public AuthTokens verifyTwoFactor(TwoFactorVerifyRequest request) {
    var verified = twoFactorService.verify(request);
    var tokens = openSession(verified.user());
    return new AuthTokens(tokens.accessToken(), tokens.expiresIn(), verified.deviceToken());
  }

  /** Salvează o sesiune nouă în tabela {@code sesiune} și emite tokenul de acces pentru ea. */
  AuthTokens openSession(User user) {
    if (!userRepository.lockAndReadActive(user.getId())) {
      throw ApiException.unauthorized(
          "CONT_DEZACTIVAT", "Contul este dezactivat. Contactează administratorul.");
    }
    Instant now = clock.instant();
    UUID tokenId = UUID.randomUUID();
    sessionRepository.save(
        new UserSession(user, tokenId, now, now.plus(properties.auth().sessionIdleTimeout())));
    IssuedToken token = jwtService.issueAccessToken(user.getId(), tokenId);
    log.info("Utilizatorul {} s-a autentificat", user.getId());
    return new AuthTokens(token.value(), token.ttl().toSeconds(), null);
  }
}
