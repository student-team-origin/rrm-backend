package ro.usv.rrm.user;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.usv.rrm.common.error.ApiException;
import ro.usv.rrm.user.dto.UserRoleRequest;

@ExtendWith(MockitoExtension.class)
class UserAdministrationServiceTest {

  @Mock private UserRepository users;
  @InjectMocks private UserAdministrationService administration;

  @Test
  void rejectsGlobalRoleWithScopeAndDuplicateRolesBeforeWriting() {
    var student = new UserRoleRequest(Role.STUDENT, ScopeType.GLOBAL, null);
    var invalid = new UserRoleRequest(Role.STUDENT, ScopeType.GLOBAL, 1L);
    for (var roles : List.of(List.of(invalid), List.of(student, student))) {
      assertThatThrownBy(() -> administration.replaceRoles(8, 1, roles))
          .isInstanceOfSatisfying(
              ApiException.class,
              error ->
                  org.assertj.core.api.Assertions.assertThat(error.getCode())
                      .isEqualTo("ROL_SAU_SCOP_INVALID"));
    }
    verifyNoInteractions(users);
  }
}
