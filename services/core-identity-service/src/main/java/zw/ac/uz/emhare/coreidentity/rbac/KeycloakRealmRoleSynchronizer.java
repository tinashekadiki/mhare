package zw.ac.uz.emhare.coreidentity.rbac;

import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import zw.ac.uz.emhare.coreidentity.provisioning.StudentPortalAccessProvisioningService.StudentUsernameAssigned;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PlatformUser;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.RoleScope;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.PlatformUserRepository;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.RoleRepository;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.UserRoleAssignmentRepository;

/**
 * Mirrors each user's active system-scope role assignments into Keycloak realm roles, the
 * authorities most services read from the access token. A local role code maps to the realm role of
 * the same name in lower case with hyphens (STUDENT to student, SYSTEM_ADMIN to system-admin), the
 * inverse of the mapping applied at sign-in. Changes sync after commit; a periodic reconciliation
 * repairs existing users and failed attempts.
 *
 * @author Tinashe K
 */
@Component
public class KeycloakRealmRoleSynchronizer {
  private static final Logger LOGGER = LoggerFactory.getLogger(KeycloakRealmRoleSynchronizer.class);

  private final PlatformUserRepository userRepository;
  private final RoleRepository roleRepository;
  private final UserRoleAssignmentRepository assignmentRepository;
  private final IdentityProvisioningPort identityProvisioning;
  private final TransactionTemplate readOnly;

  public KeycloakRealmRoleSynchronizer(
      PlatformUserRepository userRepository,
      RoleRepository roleRepository,
      UserRoleAssignmentRepository assignmentRepository,
      IdentityProvisioningPort identityProvisioning,
      PlatformTransactionManager transactionManager) {
    this.userRepository = userRepository;
    this.roleRepository = roleRepository;
    this.assignmentRepository = assignmentRepository;
    this.identityProvisioning = identityProvisioning;
    this.readOnly = new TransactionTemplate(transactionManager);
    this.readOnly.setReadOnly(true);
  }

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
  public void onAssignmentsChanged(
      UserRoleAssignmentChangeListener.UserRoleAssignmentsChanged event) {
    synchronizeQuietly(event.userId(), false);
  }

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void onStudentUsernameAssigned(StudentUsernameAssigned event) {
    try {
      identityProvisioning.synchronizeStudentUsername(
          event.keycloakUserId(), event.studentNumber());
    } catch (RuntimeException failure) {
      LOGGER.warn(
          "Student username synchronization failed for subject {}. Will retry. ({})",
          event.keycloakUserId(),
          failure.getClass().getSimpleName());
    }
  }

  @Scheduled(
      initialDelayString = "${emhare.identity-provisioning.realm-role-sync.initial-delay:PT1M}",
      fixedDelayString = "${emhare.identity-provisioning.realm-role-sync.interval:PT6H}")
  public void reconcileAll() {
    for (UUID userId :
        readOnly.execute(
            status ->
                userRepository.findAll().stream()
                    .filter(user -> user.getKeycloakUserId() != null)
                    .map(PlatformUser::getId)
                    .toList())) {
      synchronizeQuietly(userId);
    }
  }

  /** Synchronizes one user; failures are logged and retried by the next reconciliation. */
  public void synchronizeQuietly(UUID userId) {
    synchronizeQuietly(userId, true);
  }

  private void synchronizeQuietly(UUID userId, boolean reconcileUsername) {
    try {
      RealmRoleState state = readOnly.execute(status -> state(userId));
      if (state == null) return;
      if (reconcileUsername && state.granted().contains("student")) {
        userRepository
            .provisionedStudentNumber(userId)
            .ifPresent(
                number ->
                    onStudentUsernameAssigned(
                        new StudentUsernameAssigned(state.keycloakUserId(), number)));
      }
      identityProvisioning.synchronizeRealmRoles(
          state.keycloakUserId(), state.granted(), state.managed());
    } catch (RuntimeException exception) {
      LOGGER.warn(
          "Keycloak access for user {} could not be synchronized; will retry. ({})",
          userId,
          exception.getClass().getSimpleName());
    }
  }

  private RealmRoleState state(UUID userId) {
    PlatformUser user = userRepository.findById(userId).orElse(null);
    if (user == null || user.getKeycloakUserId() == null) return null;
    Set<String> managed =
        roleRepository.findAll().stream()
            .filter(role -> role.getScope() == RoleScope.SYSTEM)
            .map(role -> realmRoleName(role.getCode()))
            .collect(Collectors.toSet());
    Instant now = Instant.now();
    Set<String> granted =
        assignmentRepository.findByUserIdAndDeletedAtIsNull(userId).stream()
            .filter(assignment -> assignment.isActiveAt(now))
            .filter(assignment -> assignment.getRole().getScope() == RoleScope.SYSTEM)
            .map(assignment -> realmRoleName(assignment.getRole().getCode()))
            .collect(Collectors.toSet());
    return new RealmRoleState(user.getKeycloakUserId(), granted, managed);
  }

  static String realmRoleName(String roleCode) {
    return roleCode.trim().toLowerCase(Locale.ROOT).replace('_', '-');
  }

  private record RealmRoleState(UUID keycloakUserId, Set<String> granted, Set<String> managed) {}
}
