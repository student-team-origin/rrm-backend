package ro.usv.rrm.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Identifică provocarea pentru care se solicită codul prin e-mail. */
public record TwoFactorEmailRequest(@NotBlank @Size(max = 1024) String challengeId) {

  @Override
  public String toString() {
    return "TwoFactorEmailRequest";
  }
}
