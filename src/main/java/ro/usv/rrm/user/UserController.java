package ro.usv.rrm.user;

import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ro.usv.rrm.auth.AuthenticatedUser;
import ro.usv.rrm.common.web.PageResponse;
import ro.usv.rrm.user.dto.CreateUserRequest;
import ro.usv.rrm.user.dto.UpdateUserRequest;
import ro.usv.rrm.user.dto.UserResponse;
import ro.usv.rrm.user.dto.UserRoleRequest;
import ro.usv.rrm.user.dto.UserRoleResponse;

/** Administrarea utilizatorilor (tag-ul {@code Utilizatori} din contract). */
@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
public class UserController {

  private final UserService userService;
  private final UserAdministrationService administration;

  /** Toți utilizatorii pentru Administrator; doar conturile active pentru Coordonator. */
  @GetMapping
  @PreAuthorize("hasAnyRole('SYSTEM_ADMIN', 'GRANT_COORDINATOR')")
  public PageResponse<UserResponse> getUsers(
      @AuthenticationPrincipal AuthenticatedUser actor,
      @RequestParam(required = false) Role rol,
      @RequestParam(required = false) String q,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return actor.isSystemAdmin()
        ? userService.search(rol, q, page, size)
        : userService.searchActive(rol, q, page, size);
  }

  /** Detaliile unui utilizator: Administratorul de sistem sau utilizatorul însuși. */
  @GetMapping("/{userId}")
  @PreAuthorize("@access.isSelfOrAdmin(#userId)")
  public UserResponse getUser(@PathVariable Long userId) {
    return userService.findById(userId);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasRole('SYSTEM_ADMIN')")
  public UserResponse invite(@Valid @RequestBody CreateUserRequest request) {
    return administration.invite(request);
  }

  @PatchMapping("/{userId}")
  @PreAuthorize("hasRole('SYSTEM_ADMIN')")
  public UserResponse update(
      @PathVariable long userId,
      @AuthenticationPrincipal AuthenticatedUser actor,
      @Valid @RequestBody UpdateUserRequest request) {
    return administration.update(userId, actor.userId(), request);
  }

  @PutMapping("/{userId}/roles")
  @PreAuthorize("hasRole('SYSTEM_ADMIN')")
  public List<UserRoleResponse> replaceRoles(
      @PathVariable long userId,
      @AuthenticationPrincipal AuthenticatedUser actor,
      @RequestBody List<UserRoleRequest> roles) {
    return administration.replaceRoles(userId, actor.userId(), roles);
  }
}
