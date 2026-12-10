package ro.usv.rrm.grant.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Datele necesare pentru crearea unui grant. */
public record CreateGrantRequest(
    @NotBlank @Size(max = 40) String cod,
    @NotNull @Positive Long coordonatorId,
    @NotNull @PositiveOrZero @Digits(integer = 5, fraction = 2) BigDecimal oreAlocate,
    @NotNull LocalDate dataStart,
    @NotNull LocalDate dataSfarsit) {}
