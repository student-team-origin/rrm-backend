package ro.usv.rrm.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import ro.usv.rrm.user.User;

/** Datele pentru invitarea unui utilizator. */
public record CreateUserRequest(
    @NotBlank @Size(max = 120) String nume,
    @NotBlank @Email @Size(max = 160) String email,
    @NotEmpty List<UserRoleRequest> roluri) {

  public CreateUserRequest {
    if (email != null) {
      email = User.normalizeEmail(email);
    }
  }
}
