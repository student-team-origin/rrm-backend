package ro.usv.rrm.notification;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ro.usv.rrm.auth.AuthenticatedUser;

/** Panoul personal de notificări. Toate operațiile sunt limitate la utilizatorul autentificat. */
@RestController
@RequestMapping("/notifications")
@RequiredArgsConstructor
public class NotificationController {

  private final NotificationService service;

  @GetMapping
  List<NotificationResponse> list(
      @AuthenticationPrincipal AuthenticatedUser user,
      @RequestParam(defaultValue = "false") boolean necitite) {
    return service.list(user.userId(), necitite);
  }

  @PatchMapping("/{notificationId}/read")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("isAuthenticated()")
  void markRead(
      @AuthenticationPrincipal AuthenticatedUser user, @PathVariable long notificationId) {
    service.markRead(user.userId(), notificationId);
  }

  @PostMapping("/read-all")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("isAuthenticated()")
  void markAllRead(@AuthenticationPrincipal AuthenticatedUser user) {
    service.markAllRead(user.userId());
  }
}
