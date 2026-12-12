package ro.usv.rrm.user;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.usv.rrm.auth.UserSessionRepository;
import ro.usv.rrm.common.error.ApiException;
import ro.usv.rrm.grant.GrantRepository;
import ro.usv.rrm.laboratory.LaboratoryRepository;
import ro.usv.rrm.user.dto.CreateUserRequest;
import ro.usv.rrm.user.dto.UpdateUserRequest;
import ro.usv.rrm.user.dto.UserResponse;
import ro.usv.rrm.user.dto.UserRoleRequest;
import ro.usv.rrm.user.dto.UserRoleResponse;

/** Crearea conturilor și administrarea rolurilor cu scop. */
@Service
@RequiredArgsConstructor
public class UserAdministrationService {

  private static final SecureRandom RANDOM = new SecureRandom();

  private final UserRepository users;
  private final GrantRepository grants;
  private final LaboratoryRepository laboratories;
  private final UserSessionRepository sessions;
  private final PasswordEncoder passwords;
  private final UserInvitationMailer mailer;
  private final ApplicationEventPublisher events;

  /** Creează utilizatorul și programează livrarea parolei după commit. */
  @Transactional
  public UserResponse invite(CreateUserRequest request) {
    if (users.findByEmail(request.email()).isPresent()) {
      throw duplicateEmail();
    }
    validateRoles(request.roluri());
    mailer.requireConfiguredSender();
    byte[] random = new byte[24];
    RANDOM.nextBytes(random);
    String temporaryPassword = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    User user =
        new User(request.nume().strip(), request.email(), passwords.encode(temporaryPassword));
    user.setPasswordChangeRequired(true);
    addRoles(user, request.roluri());
    try {
      users.saveAndFlush(user);
    } catch (DataIntegrityViolationException exception) {
      if (exception.getCause() instanceof ConstraintViolationException constraint
          && "utilizator_email_key".equals(constraint.getConstraintName())) {
        throw duplicateEmail();
      }
      throw exception;
    }
    events.publishEvent(new UserInvitation(user.getId(), user.getEmail(), temporaryPassword));
    return UserResponse.from(user);
  }

  /** Actualizează contul și revocă sesiunile în aceeași tranzacție la dezactivare. */
  @Transactional
  public UserResponse update(long id, long actorId, UpdateUserRequest request) {
    if (id == actorId && Boolean.FALSE.equals(request.activ())) {
      throw ApiException.conflict("AUTO_DEZACTIVARE_INTERZISA", "Nu poți dezactiva propriul cont.");
    }
    User user = lockUser(id);
    if (request.nume() != null) {
      if (request.nume().isBlank()) {
        throw ApiException.badRequest("NUME_INVALID", "Numele este obligatoriu.");
      }
      user.setName(request.nume().strip());
    }
    if (request.activ() != null) {
      user.setActive(request.activ());
      if (!user.isActive()) {
        sessions.revokeAllByUserId(id);
      }
    }
    return UserResponse.from(user);
  }

  /** Înlocuiește lista de roluri cu scop a utilizatorului. */
  @Transactional
  public List<UserRoleResponse> replaceRoles(long id, long actorId, List<UserRoleRequest> roles) {
    validateRoles(roles);
    if (id == actorId && roles.stream().noneMatch(role -> role.rol() == Role.SYSTEM_ADMIN)) {
      throw ApiException.conflict(
          "AUTO_REVOCARE_ADMIN_INTERZISA", "Nu îți poți revoca rolul de administrator.");
    }
    User user = lockUser(id);
    user.getRoles().clear();
    // Ștergerile trebuie să precede inserarea rolurilor care au același scop.
    users.flush();
    addRoles(user, roles);
    return user.getRoles().stream().map(UserRoleResponse::from).toList();
  }

  private void validateRoles(List<UserRoleRequest> roles) {
    if (roles == null || roles.isEmpty()) {
      throw ApiException.badRequest("ROLURI_LIPSA", "Alege cel puțin un rol.");
    }
    var seen = new HashSet<UserRoleRequest>();
    for (UserRoleRequest role : roles) {
      if (role == null || role.rol() == null || role.tipScop() == null || !seen.add(role)) {
        throw invalidScope();
      }
      Long scope = role.scopId();
      boolean valid =
          switch (role.rol()) {
            case STUDENT, SYSTEM_ADMIN -> role.tipScop() == ScopeType.GLOBAL && scope == null;
            case GRANT_COORDINATOR ->
                role.tipScop() == ScopeType.GRANT
                    && scope != null
                    && scope > 0
                    && grants.existsById(scope);
            case LAB_MANAGER ->
                role.tipScop() == ScopeType.LABORATORY
                    && scope != null
                    && scope > 0
                    && laboratories.existsById(scope);
          };
      if (!valid) {
        throw invalidScope();
      }
    }
  }

  private static void addRoles(User user, List<UserRoleRequest> roles) {
    roles.forEach(
        role -> user.getRoles().add(new UserRole(user, role.rol(), role.tipScop(), role.scopId())));
  }

  private User lockUser(long id) {
    return users
        .findForAdministration(id)
        .orElseThrow(() ->
            ApiException.notFound(
                "UTILIZATOR_INEXISTENT", "Utilizatorul cu id-ul " + id + " nu există."));
  }

  private static ApiException invalidScope() {
    return ApiException.badRequest(
        "ROL_SAU_SCOP_INVALID", "Rolurile și scopurile trebuie să fie valide și unice.");
  }

  private static ApiException duplicateEmail() {
    return ApiException.conflict("EMAIL_EXISTENT", "Există deja un utilizator cu această adresă.");
  }
}
