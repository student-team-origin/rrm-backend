package ro.usv.rrm.grant;

import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ro.usv.rrm.auth.AuthenticatedUser;
import ro.usv.rrm.grant.dto.AddGrantMemberRequest;
import ro.usv.rrm.grant.dto.CreateGrantRequest;
import ro.usv.rrm.grant.dto.GrantMemberResponse;
import ro.usv.rrm.grant.dto.GrantResponse;
import ro.usv.rrm.grant.dto.UpdateGrantRequest;

/** Granturile de cercetare (tag-ul {@code Granturi} din contract). */
@RestController
@RequestMapping("/grants")
@RequiredArgsConstructor
public class GrantController {

  private final GrantService grantService;
  private final GrantAdministrationService administration;

  /** Granturile din care face parte utilizatorul curent (toate, pentru administrator). */
  @GetMapping
  public List<GrantResponse> getGrants(@AuthenticationPrincipal AuthenticatedUser user) {
    return grantService.findVisibleTo(user);
  }

  /** Detaliile unui grant: administratorul, coordonatorul și membrii lui; altfel 403. */
  @GetMapping("/{grantId}")
  @PreAuthorize("@grantAccess.canView(#grantId)")
  public GrantResponse getGrant(@PathVariable Long grantId) {
    return grantService.findById(grantId);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasRole('SYSTEM_ADMIN')")
  public GrantResponse create(@Valid @RequestBody CreateGrantRequest request) {
    return administration.create(request);
  }

  @PatchMapping("/{grantId}")
  @PreAuthorize("hasRole('SYSTEM_ADMIN')")
  public GrantResponse update(
      @PathVariable long grantId, @Valid @RequestBody UpdateGrantRequest request) {
    return administration.update(grantId, request);
  }

  @GetMapping("/{grantId}/members")
  @PreAuthorize("@grantAccess.canManageMembers(#grantId)")
  public List<GrantMemberResponse> members(@PathVariable long grantId) {
    return administration.members(grantId);
  }

  @PostMapping("/{grantId}/members")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("@grantAccess.canManageMembers(#grantId)")
  public GrantMemberResponse addMember(
      @PathVariable long grantId, @Valid @RequestBody AddGrantMemberRequest request) {
    return administration.addMember(grantId, request.utilizatorId());
  }

  @DeleteMapping("/{grantId}/members/{userId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("@grantAccess.canManageMembers(#grantId)")
  public void removeMember(@PathVariable long grantId, @PathVariable long userId) {
    administration.removeMember(grantId, userId);
  }
}
