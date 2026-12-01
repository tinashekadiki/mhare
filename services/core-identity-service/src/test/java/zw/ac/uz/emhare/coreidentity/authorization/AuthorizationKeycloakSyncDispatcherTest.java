package zw.ac.uz.emhare.coreidentity.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationKeycloakSyncEvent;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationKeycloakSyncEventRepository;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PlatformUser;
import zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence.PlatformUserRepository;

/** Durable Keycloak projection success, retry, and drift behavior. @author Tinashe K */
class AuthorizationKeycloakSyncDispatcherTest {

  private static final Instant NOW = Instant.parse("2026-09-01T08:00:00Z");

  @Test
  void prioritizesNewProjectionWorkAheadOfDueRetries() throws NoSuchMethodException {
    Query queueQuery =
        AuthorizationKeycloakSyncEventRepository.class
            .getMethod("lockPending", Instant.class, Pageable.class)
            .getAnnotation(Query.class);

    assertThat(queueQuery.value()).contains("case when event.status = 'PENDING' then 0 else 1 end");
  }

  @Test
  void reconciliationLocksTheOldestSyncedAssignmentsSoEveryAssignmentRotatesThrough()
      throws NoSuchMethodException {
    Query reconciliationQuery =
        AuthorizationKeycloakSyncEventRepository.class
            .getMethod("lockAssignmentsForReconciliation", String.class, Pageable.class)
            .getAnnotation(Query.class);

    assertThat(reconciliationQuery.value())
        .contains("event.aggregateType = 'ASSIGNMENT'")
        .contains("event.processedAt asc");
  }

  @Test
  void dispatchesPublishedRoleAndMarksProjectionSynchronized() {
    AuthorizationKeycloakSyncEventRepository events =
        mock(AuthorizationKeycloakSyncEventRepository.class);
    AuthorizationKeycloakProjectionPort projection =
        mock(AuthorizationKeycloakProjectionPort.class);
    AuthorizationKeycloakSyncEvent event =
        new AuthorizationKeycloakSyncEvent(
            "ROLE_BUNDLE",
            UUID.randomUUID(),
            "UPSERT_CLIENT_ROLE",
            Map.of(
                "roleCode", "FACULTY_ADMISSIONS",
                "roleName", "Faculty admissions",
                "description", "Scoped admissions work"),
            "checksum",
            NOW);
    when(events.lockPending(eq(NOW), any())).thenReturn(List.of(event));

    dispatcher(events, projection).dispatchPending();

    verify(projection)
        .upsertClientRole("FACULTY_ADMISSIONS", "Faculty admissions", "Scoped admissions work");
    assertThat(event.getStatus()).isEqualTo("SYNCED");
    assertThat(event.getAttemptCount()).isZero();
  }

  @Test
  void projectsPermissionRolesAndRoleCompositesForAdr0023() {
    AuthorizationKeycloakSyncEventRepository events =
        mock(AuthorizationKeycloakSyncEventRepository.class);
    AuthorizationKeycloakProjectionPort projection =
        mock(AuthorizationKeycloakProjectionPort.class);
    AuthorizationKeycloakSyncEvent permission =
        new AuthorizationKeycloakSyncEvent(
            "PERMISSION",
            UUID.randomUUID(),
            "UPSERT_PERMISSION_ROLE",
            Map.of(
                "permissionCode", "FINANCE_FEE_STRUCTURE_READ",
                "name", "View fee structures",
                "description", "View fee structures"),
            "checksum-1",
            NOW);
    AuthorizationKeycloakSyncEvent composites =
        new AuthorizationKeycloakSyncEvent(
            "ROLE_BUNDLE",
            UUID.randomUUID(),
            "SET_ROLE_PERMISSIONS",
            Map.of(
                "roleCode",
                "APPLICATION_FEE_SETUP",
                "permissionCodes",
                List.of("FINANCE_FEE_STRUCTURE_READ", "FINANCE_FEE_STRUCTURE_CREATE")),
            "checksum-2",
            NOW);
    when(events.lockPending(eq(NOW), any())).thenReturn(List.of(permission, composites));

    dispatcher(events, projection).dispatchPending();

    verify(projection)
        .upsertPermissionRole(
            "FINANCE_FEE_STRUCTURE_READ", "View fee structures", "View fee structures");
    verify(projection)
        .setRolePermissions(
            "APPLICATION_FEE_SETUP",
            java.util.Set.of("FINANCE_FEE_STRUCTURE_READ", "FINANCE_FEE_STRUCTURE_CREATE"));
    assertThat(permission.getStatus()).isEqualTo("SYNCED");
    assertThat(composites.getStatus()).isEqualTo("SYNCED");
  }

  @Test
  void schedulesBoundedRetryWithoutChangingApplicationAuthorization() {
    AuthorizationKeycloakSyncEventRepository events =
        mock(AuthorizationKeycloakSyncEventRepository.class);
    AuthorizationKeycloakProjectionPort projection =
        mock(AuthorizationKeycloakProjectionPort.class);
    AuthorizationKeycloakSyncEvent event =
        new AuthorizationKeycloakSyncEvent(
            "ASSIGNMENT",
            UUID.randomUUID(),
            "ASSIGN_CLIENT_ROLE",
            Map.of(
                "principalType", "GROUP",
                "principalReference", "/faculties/engineering/admissions",
                "roleCode", "FACULTY_ADMISSIONS"),
            "checksum",
            NOW);
    when(events.lockPending(eq(NOW), any())).thenReturn(List.of(event));
    Mockito.doThrow(new IllegalStateException("Keycloak unavailable"))
        .when(projection)
        .assignClientRole(
            AuthorizationPrincipalType.GROUP,
            "/faculties/engineering/admissions",
            null,
            "FACULTY_ADMISSIONS");

    dispatcher(events, projection).dispatchPending();

    assertThat(event.getStatus()).isEqualTo("FAILED");
    assertThat(event.getAttemptCount()).isEqualTo(1);
    assertThat(event.getLastError()).contains("Keycloak unavailable");
    assertThat(event.getNextAttemptAt()).isAfter(NOW);
  }

  @Test
  void detectsExternalMappingDrift() {
    AuthorizationKeycloakSyncEventRepository events =
        mock(AuthorizationKeycloakSyncEventRepository.class);
    AuthorizationKeycloakProjectionPort projection =
        mock(AuthorizationKeycloakProjectionPort.class);
    AuthorizationKeycloakSyncEvent event =
        new AuthorizationKeycloakSyncEvent(
            "ASSIGNMENT",
            UUID.randomUUID(),
            "ASSIGN_CLIENT_ROLE",
            Map.of(
                "principalType", "GROUP",
                "principalReference", "/faculties/engineering/admissions",
                "roleCode", "FACULTY_ADMISSIONS"),
            "checksum",
            NOW);
    event.markSynced(NOW);
    when(events.lockAssignmentsForReconciliation(eq("SYNCED"), any())).thenReturn(List.of(event));
    when(projection.hasClientRole(
            AuthorizationPrincipalType.GROUP,
            "/faculties/engineering/admissions",
            null,
            "FACULTY_ADMISSIONS"))
        .thenReturn(false);

    dispatcher(events, projection).reconcileAssignments();

    assertThat(event.getStatus()).isEqualTo("DRIFTED");
    assertThat(event.getLastError()).contains("differs from Core Identity");
  }

  @Test
  void dispatchesUserAssignmentAndGroupRemovalWithResolvedKeycloakSubject() {
    AuthorizationKeycloakSyncEventRepository events =
        mock(AuthorizationKeycloakSyncEventRepository.class);
    AuthorizationKeycloakProjectionPort projection =
        mock(AuthorizationKeycloakProjectionPort.class);
    PlatformUserRepository users = mock(PlatformUserRepository.class);
    UUID localUserId = UUID.randomUUID();
    UUID keycloakUserId = UUID.randomUUID();
    PlatformUser user = new PlatformUser(keycloakUserId, "officer", "officer@uz.ac.zw", "Officer");
    AuthorizationKeycloakSyncEvent assign =
        assignmentEvent("ASSIGN_CLIENT_ROLE", "USER", localUserId.toString());
    AuthorizationKeycloakSyncEvent remove =
        assignmentEvent("REMOVE_CLIENT_ROLE", "GROUP", "/faculties/engineering/admissions");
    when(events.lockPending(eq(NOW), any())).thenReturn(List.of(assign, remove));
    when(users.findById(localUserId)).thenReturn(java.util.Optional.of(user));

    dispatcher(events, users, projection).dispatchPending();

    verify(projection)
        .assignClientRole(
            AuthorizationPrincipalType.USER,
            localUserId.toString(),
            keycloakUserId,
            "FACULTY_ADMISSIONS");
    verify(projection)
        .removeClientRole(
            AuthorizationPrincipalType.GROUP,
            "/faculties/engineering/admissions",
            null,
            "FACULTY_ADMISSIONS");
    assertThat(assign.getStatus()).isEqualTo("SYNCED");
    assertThat(remove.getStatus()).isEqualTo("SYNCED");
  }

  @Test
  void failsMalformedUnknownAndUnlinkedProjectionWorkWithoutBroadeningAccess() {
    AuthorizationKeycloakSyncEventRepository events =
        mock(AuthorizationKeycloakSyncEventRepository.class);
    AuthorizationKeycloakProjectionPort projection =
        mock(AuthorizationKeycloakProjectionPort.class);
    PlatformUserRepository users = mock(PlatformUserRepository.class);
    UUID absentUserId = UUID.randomUUID();
    UUID unlinkedUserId = UUID.randomUUID();
    PlatformUser unlinked = new PlatformUser(null, "unlinked", "unlinked@uz.ac.zw", "Unlinked");
    AuthorizationKeycloakSyncEvent unknown =
        new AuthorizationKeycloakSyncEvent(
            "ROLE_BUNDLE", UUID.randomUUID(), "UNKNOWN", Map.of(), "unknown", NOW);
    AuthorizationKeycloakSyncEvent invalidReference =
        assignmentEvent("ASSIGN_CLIENT_ROLE", "USER", "not-a-uuid");
    AuthorizationKeycloakSyncEvent absent =
        assignmentEvent("ASSIGN_CLIENT_ROLE", "USER", absentUserId.toString());
    AuthorizationKeycloakSyncEvent unlinkedEvent =
        assignmentEvent("ASSIGN_CLIENT_ROLE", "USER", unlinkedUserId.toString());
    AuthorizationKeycloakSyncEvent missingRole =
        new AuthorizationKeycloakSyncEvent(
            "ROLE_BUNDLE",
            UUID.randomUUID(),
            "UPSERT_CLIENT_ROLE",
            Map.of("roleCode", " "),
            "missing",
            NOW);
    AuthorizationKeycloakSyncEvent absentRoleCode =
        new AuthorizationKeycloakSyncEvent(
            "ROLE_BUNDLE",
            UUID.randomUUID(),
            "UPSERT_CLIENT_ROLE",
            Map.of("roleName", "Incomplete role", "description", "Missing code"),
            "absent",
            NOW);
    when(events.lockPending(eq(NOW), any()))
        .thenReturn(
            List.of(unknown, invalidReference, absent, unlinkedEvent, missingRole, absentRoleCode));
    when(users.findById(absentUserId)).thenReturn(java.util.Optional.empty());
    when(users.findById(unlinkedUserId)).thenReturn(java.util.Optional.of(unlinked));

    dispatcher(events, users, projection).dispatchPending();

    assertThat(
            List.of(unknown, invalidReference, absent, unlinkedEvent, missingRole, absentRoleCode))
        .allSatisfy(event -> assertThat(event.getStatus()).isEqualTo("FAILED"));
    verifyNoInteractions(projection);
  }

  @Test
  void reconciliationIgnoresRolesAcceptsMatchingStateAndCapturesLookupFailureAsDrift() {
    AuthorizationKeycloakSyncEventRepository events =
        mock(AuthorizationKeycloakSyncEventRepository.class);
    AuthorizationKeycloakProjectionPort projection =
        mock(AuthorizationKeycloakProjectionPort.class);
    AuthorizationKeycloakSyncEvent matchingRemoval =
        assignmentEvent("REMOVE_CLIENT_ROLE", "GROUP", "/removed");
    AuthorizationKeycloakSyncEvent matchingAssignment =
        assignmentEvent("ASSIGN_CLIENT_ROLE", "GROUP", "/assigned");
    AuthorizationKeycloakSyncEvent lookupFailure =
        assignmentEvent("ASSIGN_CLIENT_ROLE", "GROUP", "/failure");
    List.of(matchingRemoval, matchingAssignment, lookupFailure)
        .forEach(event -> event.markSynced(NOW.minusSeconds(300)));
    when(events.lockAssignmentsForReconciliation(eq("SYNCED"), any()))
        .thenReturn(List.of(matchingRemoval, matchingAssignment, lookupFailure));
    when(projection.hasClientRole(
            AuthorizationPrincipalType.GROUP, "/removed", null, "FACULTY_ADMISSIONS"))
        .thenReturn(false);
    when(projection.hasClientRole(
            AuthorizationPrincipalType.GROUP, "/assigned", null, "FACULTY_ADMISSIONS"))
        .thenReturn(true);
    when(projection.hasClientRole(
            AuthorizationPrincipalType.GROUP, "/failure", null, "FACULTY_ADMISSIONS"))
        .thenThrow(new IllegalStateException("Keycloak unavailable"));

    dispatcher(events, projection).reconcileAssignments();

    assertThat(matchingRemoval.getStatus()).isEqualTo("SYNCED");
    assertThat(matchingAssignment.getStatus()).isEqualTo("SYNCED");
    assertThat(matchingRemoval.getProcessedAt()).isEqualTo(NOW);
    assertThat(matchingAssignment.getProcessedAt()).isEqualTo(NOW);
    assertThat(lookupFailure.getStatus()).isEqualTo("DRIFTED");
    assertThat(lookupFailure.getLastError()).contains("Keycloak unavailable");
  }

  private AuthorizationKeycloakSyncDispatcher dispatcher(
      AuthorizationKeycloakSyncEventRepository events,
      AuthorizationKeycloakProjectionPort projection) {
    return dispatcher(events, mock(PlatformUserRepository.class), projection);
  }

  private AuthorizationKeycloakSyncDispatcher dispatcher(
      AuthorizationKeycloakSyncEventRepository events,
      PlatformUserRepository users,
      AuthorizationKeycloakProjectionPort projection) {
    return new AuthorizationKeycloakSyncDispatcher(
        events, users, projection, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private AuthorizationKeycloakSyncEvent assignmentEvent(
      String actionCode, String principalType, String principalReference) {
    return new AuthorizationKeycloakSyncEvent(
        "ASSIGNMENT",
        UUID.randomUUID(),
        actionCode,
        Map.of(
            "principalType", principalType,
            "principalReference", principalReference,
            "roleCode", "FACULTY_ADMISSIONS"),
        UUID.randomUUID().toString(),
        NOW);
  }
}
