package zw.ac.uz.emhare.coreidentity.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationApprovalRequest;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationAssignment;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationAssignmentStatus;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationCapability;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationConflictRule;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationKeycloakSyncEvent;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPermissionEpoch;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRiskLevel;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleBundle;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleScopeSlot;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleVersion;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleVersionGrant;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationVersionPolicy;

/** Complete domain-boundary coverage for governed authorization records. @author Tinashe K */
class AuthorizationDomainInvariantsTest {

  private static final Instant NOW = Instant.parse("2026-09-01T08:00:00Z");

  @Test
  void capabilityNormalizesItsManifestAndRejectsIncompleteOrUnsupportedDefinitions() {
    AuthorizationCapability capability =
        capability(
            Set.of(AuthorizationScopeType.INSTITUTION, AuthorizationScopeType.ACADEMIC_UNIT));

    assertThat(capability.getCode()).isEqualTo("ADMISSIONS_RECOMMEND");
    assertThat(capability.getServiceCode()).isEqualTo("ADMISSIONS");
    assertThat(capability.allows(AuthorizationScopeType.INSTITUTION)).isTrue();
    assertThat(capability.allows(AuthorizationScopeType.SELF)).isFalse();
    assertThat(capability.allows(null)).isFalse();
    assertThat(capability.getAllowedScopeTypes())
        .containsExactlyInAnyOrder("INSTITUTION", "ACADEMIC_UNIT");

    assertThatThrownBy(
            () ->
                new AuthorizationCapability(
                    null,
                    "ADMISSIONS",
                    "Recommend",
                    "Recommend applications",
                    AuthorizationRiskLevel.CRITICAL,
                    Set.of(AuthorizationScopeType.INSTITUTION),
                    "1",
                    NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Code");
    assertThatThrownBy(
            () ->
                capability.refresh(
                    " ",
                    "Recommend",
                    "Recommend applications",
                    AuthorizationRiskLevel.CRITICAL,
                    Set.of(AuthorizationScopeType.INSTITUTION),
                    "1",
                    true,
                    NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Code");
    assertThatThrownBy(
            () ->
                capability.refresh(
                    "ADMISSIONS",
                    " ",
                    "Recommend applications",
                    AuthorizationRiskLevel.CRITICAL,
                    Set.of(AuthorizationScopeType.INSTITUTION),
                    "1",
                    true,
                    NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("name");
    assertThatThrownBy(
            () ->
                capability.refresh(
                    "ADMISSIONS",
                    "Recommend",
                    null,
                    AuthorizationRiskLevel.CRITICAL,
                    Set.of(AuthorizationScopeType.INSTITUTION),
                    "1",
                    true,
                    NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("description");
    assertThatThrownBy(
            () ->
                capability.refresh(
                    "ADMISSIONS",
                    "Recommend",
                    "Recommend applications",
                    null,
                    Set.of(AuthorizationScopeType.INSTITUTION),
                    "1",
                    true,
                    NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("risk");
    assertThatThrownBy(
            () ->
                capability.refresh(
                    "ADMISSIONS",
                    "Recommend",
                    "Recommend applications",
                    AuthorizationRiskLevel.CRITICAL,
                    Set.of(),
                    "1",
                    true,
                    NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("scope");
    assertThatThrownBy(
            () ->
                capability.refresh(
                    "ADMISSIONS",
                    "Recommend",
                    "Recommend applications",
                    AuthorizationRiskLevel.CRITICAL,
                    null,
                    "1",
                    true,
                    NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("scope");
  }

  @Test
  void roleBundleNormalizesMetadataAndCannotBeEditedAfterRetirement() {
    AuthorizationRoleBundle bundle =
        new AuthorizationRoleBundle(" faculty admissions ", " Faculty admissions ", " ", false);

    assertThat(bundle.getCode()).isEqualTo("FACULTY_ADMISSIONS");
    assertThat(bundle.getName()).isEqualTo("Faculty admissions");
    assertThat(bundle.getDescription()).isNull();
    assertThatThrownBy(() -> bundle.publish(null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("version");

    UUID versionId = UUID.randomUUID();
    bundle.updateDraftMetadata("Admissions reviewer", " Unit-scoped review ");
    bundle.publish(versionId);
    assertThat(bundle.getCurrentPublishedVersionId()).isEqualTo(versionId);
    assertThat(bundle.getDescription()).isEqualTo("Unit-scoped review");

    bundle.retire();
    assertThatThrownBy(() -> bundle.updateDraftMetadata("Changed", null))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("retired");
    assertThatThrownBy(() -> new AuthorizationRoleBundle(" ", "Role", null, false))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("code");
    assertThatThrownBy(() -> new AuthorizationRoleBundle("ROLE", null, null, false))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("name");
  }

  @Test
  void scopeSlotsAndGrantsEnforceCapabilityScopeCompatibility() {
    AuthorizationRoleBundle bundle = new AuthorizationRoleBundle("ROLE", "Role", null, false);
    AuthorizationRoleVersion version = new AuthorizationRoleVersion(bundle, 1, "Initial version");
    AuthorizationCapability capability = capability(Set.of(AuthorizationScopeType.ACADEMIC_UNIT));

    assertThatThrownBy(
            () ->
                new AuthorizationRoleScopeSlot(
                    null, "unit", AuthorizationScopeType.ACADEMIC_UNIT, true, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AuthorizationRoleScopeSlot(version, "unit", null, true, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                new AuthorizationRoleScopeSlot(
                    version, " ", AuthorizationScopeType.ACADEMIC_UNIT, true, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("key");
    assertThatThrownBy(
            () ->
                new AuthorizationRoleScopeSlot(
                    version, null, AuthorizationScopeType.ACADEMIC_UNIT, true, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("key");

    AuthorizationRoleScopeSlot unitSlot =
        new AuthorizationRoleScopeSlot(
            version, " unit ", AuthorizationScopeType.ACADEMIC_UNIT, true, " Faculty ");
    assertThat(unitSlot.getSlotKey()).isEqualTo("unit");
    assertThat(unitSlot.getDescription()).isEqualTo("Faculty");
    assertThatThrownBy(() -> new AuthorizationRoleVersionGrant(null, capability, unitSlot))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AuthorizationRoleVersionGrant(version, null, unitSlot))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AuthorizationRoleVersionGrant(version, capability, null))
        .isInstanceOf(IllegalArgumentException.class);
    AuthorizationRoleScopeSlot blankDescription =
        new AuthorizationRoleScopeSlot(
            version, "blank", AuthorizationScopeType.ACADEMIC_UNIT, false, " ");
    assertThat(blankDescription.getDescription()).isNull();
    AuthorizationRoleVersionGrant validGrant =
        new AuthorizationRoleVersionGrant(version, capability, unitSlot);
    assertThat(validGrant.getRoleVersion()).isSameAs(version);

    AuthorizationRoleScopeSlot institutionSlot =
        new AuthorizationRoleScopeSlot(
            version, "institution", AuthorizationScopeType.INSTITUTION, true, null);
    assertThatThrownBy(
            () -> new AuthorizationRoleVersionGrant(version, capability, institutionSlot))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("does not allow");

    capability.refresh(
        "ADMISSIONS",
        "Recommend",
        "Recommend applications",
        AuthorizationRiskLevel.CRITICAL,
        Set.of(AuthorizationScopeType.ACADEMIC_UNIT),
        "2",
        false,
        NOW);
    assertThatThrownBy(() -> new AuthorizationRoleVersionGrant(version, capability, unitSlot))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("retired");
  }

  @Test
  void assignmentValidatesVersionDatesAndEverySupportedScopeBinding() {
    AuthorizationRoleBundle bundle = new AuthorizationRoleBundle("ROLE", "Role", null, false);
    AuthorizationRoleVersion version = new AuthorizationRoleVersion(bundle, 1, "Initial version");
    UUID requester = UUID.randomUUID();
    UUID principal = UUID.randomUUID();

    assertAssignmentRejected(
        null, principal.toString(), bundle, null, AuthorizationVersionPolicy.FLOATING, NOW, null);
    assertAssignmentRejected(
        AuthorizationPrincipalType.USER,
        principal.toString(),
        null,
        null,
        AuthorizationVersionPolicy.FLOATING,
        NOW,
        null);
    assertAssignmentRejected(
        AuthorizationPrincipalType.USER, principal.toString(), bundle, null, null, NOW, null);
    assertAssignmentRejected(
        AuthorizationPrincipalType.USER,
        null,
        bundle,
        null,
        AuthorizationVersionPolicy.FLOATING,
        NOW,
        null);
    assertAssignmentRejected(
        AuthorizationPrincipalType.USER,
        " ",
        bundle,
        null,
        AuthorizationVersionPolicy.FLOATING,
        NOW,
        null);
    assertThatThrownBy(
            () ->
                assignment(
                    principal.toString(),
                    bundle,
                    null,
                    AuthorizationVersionPolicy.FLOATING,
                    Map.of(),
                    null,
                    NOW,
                    null,
                    null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("administrator");
    assertThatThrownBy(
            () ->
                assignment(
                    principal.toString(),
                    bundle,
                    null,
                    AuthorizationVersionPolicy.PINNED,
                    Map.of(),
                    null,
                    NOW,
                    null,
                    requester))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("pinned");
    assertThatThrownBy(
            () ->
                assignment(
                    principal.toString(),
                    bundle,
                    version,
                    AuthorizationVersionPolicy.FLOATING,
                    Map.of(),
                    null,
                    NOW,
                    null,
                    requester))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("floating");
    assertThatThrownBy(
            () ->
                assignment(
                    principal.toString(),
                    bundle,
                    null,
                    AuthorizationVersionPolicy.FLOATING,
                    Map.of(),
                    null,
                    null,
                    null,
                    requester))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("dates");
    assertThatThrownBy(
            () ->
                assignment(
                    principal.toString(),
                    bundle,
                    null,
                    AuthorizationVersionPolicy.FLOATING,
                    Map.of(),
                    null,
                    NOW,
                    NOW,
                    requester))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("dates");

    assertInvalidBinding(
        bundle, principal, "institution", AuthorizationScopeType.INSTITUTION, "UZ");
    assertInvalidBinding(
        bundle, principal, "unit", AuthorizationScopeType.ACADEMIC_UNIT, "not-a-uuid");
    assertInvalidBinding(bundle, principal, "self", AuthorizationScopeType.SELF, "someone-else");
    assertThatThrownBy(
            () ->
                assignment(
                    principal.toString(),
                    bundle,
                    null,
                    AuthorizationVersionPolicy.FLOATING,
                    Map.of("self", " "),
                    List.of(
                        new AuthorizationRoleVersion.ScopeSlotDefinition(
                            "self", AuthorizationScopeType.SELF, true, null)),
                    NOW,
                    null,
                    requester))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("missing");

    AuthorizationAssignment selfAssignment =
        assignment(
            principal.toString(),
            bundle,
            null,
            AuthorizationVersionPolicy.FLOATING,
            Map.of("self", principal.toString()),
            List.of(
                new AuthorizationRoleVersion.ScopeSlotDefinition(
                    "self", AuthorizationScopeType.SELF, true, null)),
            NOW,
            null,
            requester);
    assertThat(selfAssignment.getPrincipalReference()).isEqualTo(principal.toString());

    AuthorizationAssignment allScopeTypes =
        assignment(
            principal.toString(),
            bundle,
            null,
            AuthorizationVersionPolicy.FLOATING,
            Map.of(
                "institution", "INSTITUTION", "unit", UUID.randomUUID().toString(), "self", "SELF"),
            List.of(
                new AuthorizationRoleVersion.ScopeSlotDefinition(
                    "institution", AuthorizationScopeType.INSTITUTION, true, null),
                new AuthorizationRoleVersion.ScopeSlotDefinition(
                    "unit", AuthorizationScopeType.ACADEMIC_UNIT, true, null),
                new AuthorizationRoleVersion.ScopeSlotDefinition(
                    "self", AuthorizationScopeType.SELF, true, null)),
            NOW,
            null,
            requester);
    assertThat(allScopeTypes.getScopeBindings()).containsEntry("self", "SELF");

    AuthorizationAssignment optionalScopeAssignment =
        assignment(
            principal.toString(),
            bundle,
            null,
            AuthorizationVersionPolicy.FLOATING,
            null,
            List.of(
                new AuthorizationRoleVersion.ScopeSlotDefinition(
                    "unit", AuthorizationScopeType.ACADEMIC_UNIT, false, null)),
            NOW,
            null,
            requester);
    assertThat(optionalScopeAssignment.getScopeBindings()).isEmpty();

    AuthorizationAssignment pinnedAssignment =
        assignment(
            principal.toString(),
            bundle,
            version,
            AuthorizationVersionPolicy.PINNED,
            Map.of(),
            null,
            NOW,
            null,
            requester);
    assertThat(pinnedAssignment.getRoleVersion()).isSameAs(version);
  }

  @Test
  void assignmentLifecycleRequiresIndependentDecisionsAndHonoursItsTimeWindow() {
    UUID requester = UUID.randomUUID();
    UUID checker = UUID.randomUUID();
    AuthorizationRoleBundle bundle = new AuthorizationRoleBundle("ROLE", "Role", null, false);
    AuthorizationAssignment assignment =
        assignment(
            UUID.randomUUID().toString(),
            bundle,
            null,
            AuthorizationVersionPolicy.FLOATING,
            Map.of(),
            null,
            NOW,
            NOW.plusSeconds(120),
            requester);

    assertThat(assignment.isActiveAt(NOW)).isFalse();
    assertThatThrownBy(() -> assignment.approve(requester, NOW.plusSeconds(1)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("different");
    assertThatThrownBy(() -> assignment.approve(null, NOW.plusSeconds(1)))
        .isInstanceOf(IllegalStateException.class);

    assignment.approve(checker, NOW.plusSeconds(1));
    assertThat(assignment.isActiveAt(NOW.minusSeconds(1))).isFalse();
    assertThat(assignment.isActiveAt(NOW)).isTrue();
    assertThat(assignment.isActiveAt(NOW.plusSeconds(120))).isFalse();
    assertThatThrownBy(() -> assignment.reject(UUID.randomUUID(), NOW.plusSeconds(2)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("pending");

    assignment.revoke(checker, NOW.plusSeconds(60));
    assertThat(assignment.getStatus()).isEqualTo(AuthorizationAssignmentStatus.REVOKED);
    assertThat(assignment.isActiveAt(NOW.plusSeconds(60))).isFalse();
    assertThatThrownBy(() -> assignment.revoke(checker, NOW.plusSeconds(61)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("active");

    AuthorizationAssignment rejected =
        assignment(
            UUID.randomUUID().toString(),
            bundle,
            null,
            AuthorizationVersionPolicy.FLOATING,
            Map.of(),
            null,
            NOW,
            null,
            requester);
    assertThatThrownBy(() -> rejected.reject(requester, NOW))
        .isInstanceOf(IllegalStateException.class);
    rejected.reject(checker, NOW);
    assertThat(rejected.getStatus()).isEqualTo(AuthorizationAssignmentStatus.REJECTED);
  }

  @Test
  void approvalRequestsRequireMakerCheckerAndRetainAnImmutableSnapshot() {
    UUID targetId = UUID.randomUUID();
    UUID requester = UUID.randomUUID();
    AuthorizationApprovalRequest request =
        new AuthorizationApprovalRequest(
            " ROLE_VERSION ", targetId, " PUBLISH ", requester, NOW, Map.of("version", 1));

    assertThat(request.getTargetType()).isEqualTo("ROLE_VERSION");
    assertThat(request.getRequestSnapshot()).containsEntry("version", 1);
    assertThatThrownBy(() -> request.decide(requester, true, null, NOW))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("different");

    request.decide(UUID.randomUUID(), false, " Not approved ", NOW.plusSeconds(1));
    assertThat(request.getStatus()).isEqualTo(AuthorizationApprovalRequest.Status.REJECTED);
    assertThat(request.getDecisionComment()).isEqualTo("Not approved");
    assertThatThrownBy(() -> request.decide(UUID.randomUUID(), true, null, NOW.plusSeconds(2)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("already");

    assertThatThrownBy(
            () -> new AuthorizationApprovalRequest(" ", targetId, "PUBLISH", requester, NOW, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () -> new AuthorizationApprovalRequest("ROLE", null, "PUBLISH", requester, NOW, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () -> new AuthorizationApprovalRequest("ROLE", targetId, null, requester, NOW, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                new AuthorizationApprovalRequest("ROLE", targetId, "PUBLISH", null, NOW, Map.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                new AuthorizationApprovalRequest(
                    "ROLE", targetId, "PUBLISH", requester, null, Map.of()))
        .isInstanceOf(IllegalArgumentException.class);

    AuthorizationApprovalRequest nullSnapshot =
        new AuthorizationApprovalRequest("ASSIGNMENT", targetId, "ACTIVATE", requester, NOW, null);
    assertThat(nullSnapshot.getRequestSnapshot()).isEmpty();
    assertThatThrownBy(() -> nullSnapshot.decide(null, true, "Approved", NOW))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("different");
    nullSnapshot.decide(UUID.randomUUID(), true, " ", NOW.plusSeconds(1));
    assertThat(nullSnapshot.getStatus()).isEqualTo(AuthorizationApprovalRequest.Status.APPROVED);
    assertThat(nullSnapshot.getDecisionComment()).isNull();
    AuthorizationApprovalRequest nullComment =
        new AuthorizationApprovalRequest(
            "ASSIGNMENT", UUID.randomUUID(), "ACTIVATE", requester, NOW, Map.of());
    nullComment.decide(UUID.randomUUID(), true, null, NOW.plusSeconds(1));
    assertThat(nullComment.getDecisionComment()).isNull();
  }

  @Test
  void syncEventsApplyBoundedRetriesDriftAndIdempotentTerminalRules() {
    AuthorizationKeycloakSyncEvent event =
        new AuthorizationKeycloakSyncEvent(
            " ASSIGNMENT ", UUID.randomUUID(), " PROJECT ", null, " checksum ", NOW);
    assertThat(event.getPayload()).isEmpty();
    assertThat(event.getStatus()).isEqualTo("PENDING");
    assertThatThrownBy(() -> event.markReconciled(NOW))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("synchronized");

    event.markProcessing();
    event.scheduleRetry(null, NOW);
    assertThat(event.getAttemptCount()).isEqualTo(1);
    assertThat(event.getLastError()).isEqualTo("Unknown synchronization failure");
    event.markDrifted(" ", NOW.plusSeconds(1));
    assertThat(event.getStatus()).isEqualTo("DRIFTED");
    event.markDrifted(null, NOW.plusSeconds(1));
    assertThat(event.getLastError()).isEqualTo("Unknown synchronization failure");
    event.retryNow(NOW.plusSeconds(2));
    assertThat(event.getStatus()).isEqualTo("PENDING");

    event.scheduleRetry(new IllegalStateException("x".repeat(2100)), NOW);
    assertThat(event.getLastError()).hasSize(2000);
    event.markSynced(NOW.plusSeconds(3));
    assertThat(event.getStatus()).isEqualTo("SYNCED");
    assertThatThrownBy(() -> event.retryNow(NOW.plusSeconds(4)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("does not need");

    assertThatThrownBy(
            () ->
                new AuthorizationKeycloakSyncEvent(null, UUID.randomUUID(), "SYNC", null, "x", NOW))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () -> new AuthorizationKeycloakSyncEvent("ROLE", null, "SYNC", null, "x", NOW))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                new AuthorizationKeycloakSyncEvent("ROLE", UUID.randomUUID(), " ", null, "x", NOW))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                new AuthorizationKeycloakSyncEvent(
                    "ROLE", UUID.randomUUID(), "SYNC", null, null, NOW))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void conflictAndEpochRecordsValidateAndExposeTheirPolicyState() {
    AuthorizationConflictRule rule =
        new AuthorizationConflictRule("A", "B", "HIGH", "Separate duties", true);
    assertThat(rule.matches(Set.of("A", "B"))).isTrue();
    assertThat(rule.matches(Set.of("A"))).isFalse();
    assertThat(rule.isBlocking()).isTrue();
    assertThatThrownBy(() -> new AuthorizationConflictRule(null, "B", "HIGH", "message", false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AuthorizationConflictRule("A", " ", "HIGH", "message", false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AuthorizationConflictRule("A", "B", null, "message", false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AuthorizationConflictRule("A", "B", "HIGH", " ", false))
        .isInstanceOf(IllegalArgumentException.class);

    AuthorizationPermissionEpoch epoch = new AuthorizationPermissionEpoch(" USER ", " principal ");
    epoch.increment();
    assertThat(epoch.getPrincipalType()).isEqualTo("USER");
    assertThat(epoch.getPrincipalReference()).isEqualTo("principal");
    assertThat(epoch.getPermissionEpoch()).isEqualTo(2);
    assertThatThrownBy(() -> new AuthorizationPermissionEpoch(null, "principal"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AuthorizationPermissionEpoch("USER", " "))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static AuthorizationCapability capability(Set<AuthorizationScopeType> scopeTypes) {
    return new AuthorizationCapability(
        "admissions-recommend",
        "admissions",
        "Recommend",
        "Recommend applications",
        AuthorizationRiskLevel.CRITICAL,
        scopeTypes,
        "1",
        NOW);
  }

  private static AuthorizationAssignment assignment(
      String principalReference,
      AuthorizationRoleBundle bundle,
      AuthorizationRoleVersion version,
      AuthorizationVersionPolicy policy,
      Map<String, String> bindings,
      List<AuthorizationRoleVersion.ScopeSlotDefinition> slots,
      Instant startsAt,
      Instant endsAt,
      UUID requester) {
    return new AuthorizationAssignment(
        AuthorizationPrincipalType.USER,
        principalReference,
        bundle,
        version,
        policy,
        bindings,
        slots,
        startsAt,
        endsAt,
        requester);
  }

  private static void assertAssignmentRejected(
      AuthorizationPrincipalType principalType,
      String principalReference,
      AuthorizationRoleBundle bundle,
      AuthorizationRoleVersion version,
      AuthorizationVersionPolicy policy,
      Instant startsAt,
      Instant endsAt) {
    assertThatThrownBy(
            () ->
                new AuthorizationAssignment(
                    principalType,
                    principalReference,
                    bundle,
                    version,
                    policy,
                    Map.of(),
                    null,
                    startsAt,
                    endsAt,
                    UUID.randomUUID()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static void assertInvalidBinding(
      AuthorizationRoleBundle bundle,
      UUID principal,
      String slotKey,
      AuthorizationScopeType scopeType,
      String value) {
    assertThatThrownBy(
            () ->
                assignment(
                    principal.toString(),
                    bundle,
                    null,
                    AuthorizationVersionPolicy.FLOATING,
                    Map.of(slotKey, value),
                    List.of(
                        new AuthorizationRoleVersion.ScopeSlotDefinition(
                            slotKey, scopeType, true, null)),
                    NOW,
                    null,
                    UUID.randomUUID()))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
