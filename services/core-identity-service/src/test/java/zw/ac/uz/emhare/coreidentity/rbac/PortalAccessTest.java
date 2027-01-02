package zw.ac.uz.emhare.coreidentity.rbac;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * @author Tinashe K
 */
class PortalAccessTest {
  @ParameterizedTest
  @CsvSource({
    "ACTIVE,APPLICANT,false,APPLICANT",
    "ACTIVE,STUDENT,false,STUDENT",
    "ACTIVE,APPLICANT STUDENT,false,STUDENT",
    "ACTIVE,APPLICANT,true,ADMIN",
    "ACTIVE,STUDENT,true,ADMIN",
    "ACTIVE,FINANCE,false,NONE",
    "ACTIVE,APPLICANT STAFF,false,NONE",
    "ACTIVE,,false,NONE",
    "ACTIVE,,true,ADMIN",
    "DISABLED,STUDENT,true,NONE",
    "LOCKED,APPLICANT,false,NONE"
  })
  void onePortal(String status, String roles, boolean operational, String expected) {
    var user = new CoreUserSummary(null, null, null, null, null, null, status, null);
    var assignments =
        roles == null
            ? List.<UserRoleAssignmentSummary>of()
            : Arrays.stream(roles.split(" "))
                .map(
                    code -> new UserRoleAssignmentSummary(null, null, code, null, null, null, null))
                .toList();
    var profile =
        new CurrentUserProfile(user, assignments, Set.of("applicant"), Set.of(), operational, "{}");
    assertEquals(expected, profile.portalAccess());
  }
}
