package ro.usv.rrm.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Codul de autentificare pentru o provocare 2FA emisă după login. */
public record TwoFactorVerifyRequest(
    @NotBlank @Size(max = 1024) String challengeId,
    @NotBlank @Pattern(regexp = "[0-9]{6}", message = "Codul trebuie să aibă șase cifre.")
        String cod,
    boolean tineMinteDispozitiv) {

  @Override
  public String toString() {
    return "TwoFactorVerifyRequest[tineMinteDispozitiv=" + tineMinteDispozitiv + "]";
  }
}
