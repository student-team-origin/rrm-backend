package ro.usv.rrm.grant.dto;

import java.time.LocalDate;

/** Un membru al grantului, conform contractului MembruGrant. */
public record GrantMemberResponse(long utilizatorId, String nume, LocalDate dataAderare) {}
