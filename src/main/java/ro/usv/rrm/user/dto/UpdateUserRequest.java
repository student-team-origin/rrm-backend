package ro.usv.rrm.user.dto;

import jakarta.validation.constraints.Size;

/** Câmpurile opționale de actualizat pe un cont. */
public record UpdateUserRequest(@Size(max = 120) String nume, Boolean activ) {}
