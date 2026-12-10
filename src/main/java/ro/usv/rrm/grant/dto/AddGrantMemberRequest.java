package ro.usv.rrm.grant.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** Identifică utilizatorul adăugat în grant. */
public record AddGrantMemberRequest(@NotNull @Positive Long utilizatorId) {}
