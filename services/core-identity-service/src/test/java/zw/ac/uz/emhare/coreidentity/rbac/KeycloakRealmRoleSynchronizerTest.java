package zw.ac.uz.emhare.coreidentity.rbac;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PlatformUser;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.Role;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.RoleScope;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.UserRoleAssignment;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.PlatformUserRepository;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.RoleRepository;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.UserRoleAssignmentRepository;

/**
 * @author Tinashe K
 */
class KeycloakRealmRoleSynchronizerTest {
  private final PlatformUserRepository users = mock(PlatformUserRepository.class);
  private final RoleRepository roles = mock(RoleRepository.class);
  private final UserRoleAssignmentRepository assignments = mock(UserRoleAssignmentRepository.class);
  private final IdentityProvisioningPort keycloak = mock(IdentityProvisioningPort.class);
  private final KeycloakRealmRoleSynchronizer synchronizer =
      new KeycloakRealmRoleSynchronizer(
          users, roles, assignments, keycloak, mock(PlatformTransactionManager.class));

  @Test
  void grantsActiveSystemRolesAndManagesOnlySystemRoles() {
    UUID userId = UUID.randomUUID(), keycloakId = UUID.randomUUID();
    PlatformUser user = new PlatformUser(keycloakId, "rudo", "rudo@example.test", "Rudo");
    ReflectionTestUtils.setField(user, "id", userId);
    Role student = new Role("STUDENT", "Student", RoleScope.SYSTEM, true);
    Role applicant = new Role("APPLICANT", "Applicant", RoleScope.SYSTEM, true);
    Role unitStaff =
        new Role("ACADEMIC_UNIT_STAFF", "Academic unit staff", RoleScope.ACADEMIC_UNIT, true);
    UserRoleAssignment active =
        new UserRoleAssignment(user, student, null, Instant.now().minusSeconds(60));
    UserRoleAssignment ended =
        new UserRoleAssignment(user, applicant, null, Instant.now().minusSeconds(120));
    ended.end(Instant.now().minusSeconds(30));
    when(users.findById(userId)).thenReturn(Optional.of(user));
    when(roles.findAll()).thenReturn(List.of(student, applicant, unitStaff));
    when(assignments.findByUserIdAndDeletedAtIsNull(userId)).thenReturn(List.of(active, ended));

    when(users.provisionedStudentNumber(userId)).thenReturn(Optional.of("R270001A"));
    synchronizer.synchronizeQuietly(userId);
    verify(keycloak).synchronizeStudentUsername(keycloakId, "R270001A");
    when(users.provisionedStudentNumber(userId)).thenReturn(Optional.empty());
    synchronizer.synchronizeQuietly(userId);
    verify(keycloak, org.mockito.Mockito.times(1)).synchronizeStudentUsername(any(), any());

    verify(keycloak, org.mockito.Mockito.times(2))
        .synchronizeRealmRoles(keycloakId, Set.of("student"), Set.of("student", "applicant"));
  }

  @Test
  void usernameFailureAfterCommitLeavesRoleProjectionAvailable() {
    var subject = UUID.randomUUID();
    doThrow(new IllegalStateException("unavailable"))
        .when(keycloak)
        .synchronizeStudentUsername(subject, "R270001A");
    synchronizer.onStudentUsernameAssigned(
        new zw.ac.uz.emhare.coreidentity.provisioning.StudentPortalAccessProvisioningService
            .StudentUsernameAssigned(subject, "R270001A"));
    verify(keycloak).synchronizeStudentUsername(subject, "R270001A");
  }

  @Test
  void keycloakFailuresAreContainedForTheNextReconciliation() {
    UUID userId = UUID.randomUUID();
    PlatformUser user = new PlatformUser(UUID.randomUUID(), "rudo", "rudo@example.test", "Rudo");
    when(users.findById(userId)).thenReturn(Optional.of(user));
    when(roles.findAll()).thenReturn(List.of());
    when(assignments.findByUserIdAndDeletedAtIsNull(userId)).thenReturn(List.of());
    doThrow(new IllegalStateException("Keycloak down"))
        .when(keycloak)
        .synchronizeRealmRoles(any(), any(), any());

    synchronizer.synchronizeQuietly(userId);
  }

  @Test
  void mapsRoleCodesToRealmRoleNames() {
    assertThat(KeycloakRealmRoleSynchronizer.realmRoleName("SYSTEM_ADMIN"))
        .isEqualTo("system-admin");
    assertThat(KeycloakRealmRoleSynchronizer.realmRoleName("STUDENT")).isEqualTo("student");
  }
}
