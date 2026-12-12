package ro.usv.rrm.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ro.usv.rrm.auth.dto.AuthTokens;
import ro.usv.rrm.auth.dto.LoginRequest;
import ro.usv.rrm.auth.dto.LoginResponse;
import ro.usv.rrm.auth.dto.PasswordChangeRequest;
import ro.usv.rrm.auth.dto.PasswordResetRequest;
import ro.usv.rrm.auth.dto.TwoFactorEmailRequest;
import ro.usv.rrm.auth.dto.TwoFactorVerifyRequest;
import ro.usv.rrm.user.UserService;
import ro.usv.rrm.user.dto.UserResponse;

/** Endpoint-urile de autentificare (tag-ul {@code Autentificare} din contract). */
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

  private final AuthService authService;
  private final SessionService sessionService;
  private final UserService userService;
  private final PasswordService passwords;

  @PostMapping("/forgot-password")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void requestPasswordReset(@Valid @RequestBody PasswordResetRequest request) {
    passwords.requestReset(request.email());
  }

  @PostMapping("/reset-password")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void resetPassword(@Valid @RequestBody PasswordChangeRequest request) {
    passwords.change(request, false);
  }

  @PostMapping("/initial-password")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void setInitialPassword(@Valid @RequestBody PasswordChangeRequest request) {
    passwords.change(request, true);
  }

  @PostMapping("/login")
  public LoginResponse login(
      @Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
    return authService.login(request, httpRequest.getRemoteAddr());
  }

  @PostMapping("/2fa/verify")
  public AuthTokens verifyTwoFactor(@Valid @RequestBody TwoFactorVerifyRequest request) {
    return authService.verifyTwoFactor(request);
  }

  @PostMapping("/2fa/email-code")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void sendTwoFactorEmail(@Valid @RequestBody TwoFactorEmailRequest request) {
    authService.sendTwoFactorEmail(request.challengeId());
  }

  /** Închide sesiunea curentă; tokenul ei primește apoi 401 la orice cerere. */
  @PostMapping("/logout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void logout(@AuthenticationPrincipal AuthenticatedUser user) {
    sessionService.revoke(user.sessionTokenId());
  }

  /** Utilizatorul autentificat, cu rolurile sale. */
  @GetMapping("/me")
  public UserResponse me(@AuthenticationPrincipal AuthenticatedUser user) {
    return userService.findById(user.userId());
  }
}
