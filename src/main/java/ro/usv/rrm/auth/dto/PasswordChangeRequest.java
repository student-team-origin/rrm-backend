package ro.usv.rrm.auth.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record PasswordChangeRequest(
    @NotNull @Pattern(regexp = "[A-Za-z0-9_-]{43}") String token,
    @NotNull @Size(min = 12, max = 72) String parola) {}
