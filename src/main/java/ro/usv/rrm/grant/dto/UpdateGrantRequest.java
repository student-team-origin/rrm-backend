package ro.usv.rrm.grant.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Câmpurile opționale de actualizat pe un grant. */
public record UpdateGrantRequest(
    @Positive Long coordonatorId,
    @PositiveOrZero @Digits(integer = 5, fraction = 2) BigDecimal oreAlocate,
    LocalDate dataSfarsit) {}
