package ro.usv.rrm.user.dto;

import ro.usv.rrm.user.Role;
import ro.usv.rrm.user.ScopeType;

/** Rolul și scopul cerute în operațiile de administrare. */
public record UserRoleRequest(Role rol, ScopeType tipScop, Long scopId) {}
