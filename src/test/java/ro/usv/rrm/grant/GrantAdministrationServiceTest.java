package ro.usv.rrm.grant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.usv.rrm.common.error.ApiException;
import ro.usv.rrm.grant.dto.CreateGrantRequest;
import ro.usv.rrm.grant.dto.GrantResponse;
import ro.usv.rrm.grant.dto.UpdateGrantRequest;

@ExtendWith(MockitoExtension.class)
class GrantAdministrationServiceTest {

  @Mock private GrantRepository grants;
  @Mock private GrantService grantService;
  @Mock private GrantMembershipRepository memberships;
  @InjectMocks private GrantAdministrationService administration;

  @Test
  void rejectsReversedDatesBeforeWriting() {
    var date = LocalDate.of(2026, 12, 15);
    var request = new CreateGrantRequest("TO-80", 4L, BigDecimal.TEN, date, date.minusDays(1));
    assertThatThrownBy(() -> administration.create(request))
        .isInstanceOfSatisfying(
            ApiException.class,
            error -> assertThat(error.getCode()).isEqualTo("PERIOADA_GRANT_INVALIDA"));
    verifyNoInteractions(grants, memberships);
  }

  @Test
  void rejectsAllocationBelowConsumedHours() {
    var grant = new Grant();
    grant.setAllocatedHours(BigDecimal.TEN);
    given(grantService.getBalanceForUpdate(1L))
        .willReturn(
            new GrantResponse(
                1L,
                "TO-80",
                4L,
                "Mihai Cernei",
                BigDecimal.TEN,
                BigDecimal.ONE,
                BigDecimal.valueOf(9),
                null,
                null));
    given(grants.findById(1L)).willReturn(Optional.of(grant));

    var request = new UpdateGrantRequest(null, BigDecimal.ZERO, null);
    assertThatThrownBy(() -> administration.update(1L, request))
        .isInstanceOfSatisfying(
            ApiException.class, error -> assertThat(error.getCode()).isEqualTo("ORE_SUB_CONSUM"));
    assertThat(grant.getAllocatedHours()).isEqualTo(BigDecimal.TEN);
  }
}
