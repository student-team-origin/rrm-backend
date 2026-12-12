package ro.usv.rrm.auth;

import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.usv.rrm.auth.dto.LoginResponse;
import ro.usv.rrm.common.error.ApiException;
import ro.usv.rrm.user.User;
import ro.usv.rrm.user.UserRepository;

/** Asociază identitatea OIDC verificată cu un cont ResLab existent. */
@Service
@Profile("sso")
@RequiredArgsConstructor
public class UniversitySsoService {

  private static final Set<String> DOMAINS =
      Set.of("usv.ro", "student.usv.ro", "eed.usv.ro", "usm.ro");

  private final UserRepository users;
  private final AuthService auth;
  private final TwoFactorService twoFactor;

  /** Validează adresa confirmată de provider și verifică existența contului local. */
  public String eligibleEmail(OidcUser identity) {
    var idToken = identity.getIdToken();
    String hostedDomain = idToken.getClaimAsString("hd");
    if (!Boolean.TRUE.equals(idToken.getEmailVerified())
        || idToken.getEmail() == null
        || hostedDomain == null
        || !DOMAINS.contains(hostedDomain.toLowerCase(Locale.ROOT))) {
      throw denied();
    }
    String email = User.normalizeEmail(idToken.getEmail());
    int separator = email.indexOf('@');
    if (separator <= 0 || !DOMAINS.contains(email.substring(separator + 1))) {
      throw denied();
    }
    activeUser(email);
    return email;
  }

  /** Revalidează contul la consumarea codului și aplică politica 2FA locală. */
  @Transactional
  public LoginResponse login(String email) {
    User user =
        users
            .lockByEmail(email)
            .filter(candidate -> candidate.isActive() && !candidate.isPasswordChangeRequired())
            .orElseThrow(UniversitySsoService::denied);
    if (user.isTwoFactorEnabled()) {
      return LoginResponse.twoFactorChallenge(twoFactor.createChallenge(user));
    }
    return LoginResponse.authenticated(auth.openSession(user));
  }

  private User activeUser(String email) {
    return users
        .findByEmail(email)
        .filter(User::isActive)
        .orElseThrow(UniversitySsoService::denied);
  }

  static ApiException denied() {
    return ApiException.unauthorized("SSO_REFUZAT", "Autentificarea SSO nu a putut fi finalizată.");
  }
}
