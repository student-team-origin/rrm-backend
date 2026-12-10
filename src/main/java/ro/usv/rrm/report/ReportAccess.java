package ro.usv.rrm.report;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ro.usv.rrm.auth.AccessControl;

/**
 * Cine poate vedea statisticile: administratorul pe toate, coordonatorul pe grantul lui,
 * responsabilul pe laboratorul lui, iar orice utilizator pe propriile rezervări.
 */
@Component("reportAccess")
@RequiredArgsConstructor
public class ReportAccess {

  private final AccessControl access;

  public boolean canView(Long grantId, Long laboratoryId, Long userId) {
    return access.isSystemAdmin()
        || (grantId != null && access.canManageGrant(grantId))
        || (laboratoryId != null && access.canManageLaboratory(laboratoryId))
        || (userId != null && access.isSelfOrAdmin(userId));
  }
}
