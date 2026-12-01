package zw.ac.uz.emhare.coreidentity.authorization;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationAssignmentRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationConflictRuleRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationPermissionEpochRepository;

/**
 * Effective-access evaluation must combine user and group grants without trusting Keycloak. @author
 * Tinashe K
 */
class AuthorizationEffectiveAccessTest {

  @Test
  void evaluatesUserAndGroupAssignments_withScopedCapabilitiesAndConflictWarnings() {
    UUID userId = UUID.randomUUID();
    UUID unitId = UUID.randomUUID();
    AuthorizationAssignmentRepository assignments =
        Mockito.mock(AuthorizationAssignmentRepository.class);
    AuthorizationConflictRuleRepository conflicts =
        Mockito.mock(AuthorizationConflictRuleRepository.class);
    AuthorizationPermissionEpochRepository epochs =
        Mockito.mock(AuthorizationPermissionEpochRepository.class);
    Instant now = Instant.parse("2026-09-01T08:00:00Z");

    Mockito.when(
            assignments.findEffectiveGrants(userId.toString(), Set.of("/senate/admissions"), now))
        .thenReturn(
            List.of(
                new EffectiveGrantProjection(
                    UUID.randomUUID(),
                    "FACULTY_ADMISSIONS",
                    "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
                    "ACADEMIC_UNIT",
                    unitId.toString()),
                new EffectiveGrantProjection(
                    UUID.randomUUID(),
                    "SECURITY_ADMIN",
                    "CORE_AUTHORIZATION_ROLE_MANAGE",
                    "INSTITUTION",
                    null),
                new EffectiveGrantProjection(
                    UUID.randomUUID(),
                    "SECURITY_CHECKER",
                    "CORE_AUTHORIZATION_APPROVE",
                    "INSTITUTION",
                    null)));
    Mockito.when(
            conflicts.findConflicts(
                Set.of(
                    "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
                    "CORE_AUTHORIZATION_ROLE_MANAGE",
                    "CORE_AUTHORIZATION_APPROVE")))
        .thenReturn(
            List.of(
                new EffectiveAccessConflict(
                    "HIGH",
                    "CORE_AUTHORIZATION_ROLE_MANAGE",
                    "CORE_AUTHORIZATION_APPROVE",
                    "Role makers and checkers require separate operators.")));
    Mockito.when(epochs.findEpoch("USER", userId.toString())).thenReturn(7L);

    AuthorizationPolicyService service =
        new AuthorizationPolicyService(
            assignments, conflicts, epochs, Clock.fixed(now, ZoneOffset.UTC));

    EffectiveAccessSummary access = service.effectiveAccess(userId, Set.of("/senate/admissions"));

    assertThat(access.permissionEpoch()).isEqualTo(7L);
    assertThat(access.capabilityCodes())
        .contains(
            "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
            "CORE_AUTHORIZATION_ROLE_MANAGE",
            "CORE_AUTHORIZATION_APPROVE");
    assertThat(
            access.allows(
                "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND", AuthorizationScopeType.ACADEMIC_UNIT, unitId))
        .isTrue();
    assertThat(access.conflicts()).hasSize(1);
  }

  @Test
  void simulatesHypotheticalGrants_withoutPersistingAnAssignment() {
    UUID userId = UUID.randomUUID();
    UUID unitId = UUID.randomUUID();
    AuthorizationAssignmentRepository assignments =
        Mockito.mock(AuthorizationAssignmentRepository.class);
    AuthorizationConflictRuleRepository conflicts =
        Mockito.mock(AuthorizationConflictRuleRepository.class);
    AuthorizationPermissionEpochRepository epochs =
        Mockito.mock(AuthorizationPermissionEpochRepository.class);
    Instant now = Instant.parse("2026-09-01T08:00:00Z");
    Mockito.when(assignments.findEffectiveGrants(userId.toString(), Set.of(), now))
        .thenReturn(List.of());
    Mockito.when(conflicts.findConflicts(Set.of("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND")))
        .thenReturn(List.of());

    AuthorizationPolicyService service =
        new AuthorizationPolicyService(
            assignments, conflicts, epochs, Clock.fixed(now, ZoneOffset.UTC));
    EffectiveCapabilityGrant proposedGrant =
        new EffectiveCapabilityGrant(
            null,
            "FACULTY_ADMISSIONS",
            "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
            AuthorizationScopeType.ACADEMIC_UNIT,
            unitId);

    EffectiveAccessSummary simulation =
        service.simulateAccess(userId, Set.of(), List.of(proposedGrant));

    assertThat(simulation.grants()).containsExactly(proposedGrant);
    assertThat(
            simulation.allows(
                "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND", AuthorizationScopeType.ACADEMIC_UNIT, unitId))
        .isTrue();
    assertThat(simulation.permissionEpoch()).isZero();
  }

  @Test
  void effectiveGrantAppliesEachScopeRuleAndRejectsCapabilityOrScopeMismatches() {
    UUID unitId = UUID.randomUUID();
    EffectiveCapabilityGrant institution =
        new EffectiveCapabilityGrant(
            UUID.randomUUID(), "ROLE", "REVIEW", AuthorizationScopeType.INSTITUTION, null);
    assertThat(institution.allows("REVIEW", AuthorizationScopeType.INSTITUTION, null)).isTrue();
    assertThat(institution.allows("OTHER", AuthorizationScopeType.INSTITUTION, null)).isFalse();
    assertThat(institution.allows("REVIEW", AuthorizationScopeType.ACADEMIC_UNIT, unitId))
        .isFalse();

    EffectiveCapabilityGrant academicUnit =
        new EffectiveCapabilityGrant(
            UUID.randomUUID(), "ROLE", "REVIEW", AuthorizationScopeType.ACADEMIC_UNIT, unitId);
    assertThat(academicUnit.allows("REVIEW", AuthorizationScopeType.ACADEMIC_UNIT, unitId))
        .isTrue();
    assertThat(
            academicUnit.allows("REVIEW", AuthorizationScopeType.ACADEMIC_UNIT, UUID.randomUUID()))
        .isFalse();
    EffectiveCapabilityGrant unboundAcademicUnit =
        new EffectiveCapabilityGrant(
            UUID.randomUUID(), "ROLE", "REVIEW", AuthorizationScopeType.ACADEMIC_UNIT, null);
    assertThat(unboundAcademicUnit.allows("REVIEW", AuthorizationScopeType.ACADEMIC_UNIT, unitId))
        .isFalse();

    EffectiveCapabilityGrant self =
        new EffectiveCapabilityGrant(
            UUID.randomUUID(), "ROLE", "PROFILE_EDIT", AuthorizationScopeType.SELF, unitId);
    assertThat(self.allows("PROFILE_EDIT", AuthorizationScopeType.SELF, null)).isTrue();
    assertThat(self.allows("PROFILE_EDIT", AuthorizationScopeType.SELF, unitId)).isTrue();
    assertThat(self.allows("PROFILE_EDIT", AuthorizationScopeType.SELF, UUID.randomUUID()))
        .isFalse();
    EffectiveCapabilityGrant unboundSelf =
        new EffectiveCapabilityGrant(
            UUID.randomUUID(), "ROLE", "PROFILE_EDIT", AuthorizationScopeType.SELF, null);
    assertThat(unboundSelf.allows("PROFILE_EDIT", AuthorizationScopeType.SELF, unitId)).isTrue();
  }

  @Test
  void effectiveAccessNormalizesNullCollectionsAndDeduplicatesCapabilityCodes() {
    UUID userId = UUID.randomUUID();
    EffectiveAccessSummary empty = new EffectiveAccessSummary(userId, null, null, 0);
    assertThat(empty.grants()).isEmpty();
    assertThat(empty.conflicts()).isEmpty();
    assertThat(empty.capabilityCodes()).isEmpty();

    EffectiveCapabilityGrant first =
        new EffectiveCapabilityGrant(
            UUID.randomUUID(), "ROLE_A", "REVIEW", AuthorizationScopeType.INSTITUTION, null);
    EffectiveCapabilityGrant second =
        new EffectiveCapabilityGrant(
            UUID.randomUUID(), "ROLE_B", "REVIEW", AuthorizationScopeType.INSTITUTION, null);
    assertThat(
            new EffectiveAccessSummary(userId, List.of(first, second), List.of(), 1)
                .capabilityCodes())
        .containsExactly("REVIEW");
  }

  @Test
  void policyFailsClosedForMissingUsersAndMalformedPersistedScopeData() {
    AuthorizationAssignmentRepository assignments =
        Mockito.mock(AuthorizationAssignmentRepository.class);
    AuthorizationConflictRuleRepository conflicts =
        Mockito.mock(AuthorizationConflictRuleRepository.class);
    AuthorizationPermissionEpochRepository epochs =
        Mockito.mock(AuthorizationPermissionEpochRepository.class);
    Instant now = Instant.parse("2026-09-01T08:00:00Z");
    AuthorizationPolicyService service =
        new AuthorizationPolicyService(
            assignments, conflicts, epochs, Clock.fixed(now, ZoneOffset.UTC));
    assertThat(service.effectiveAccess(null, null).grants()).isEmpty();

    UUID userId = UUID.randomUUID();
    UUID selfId = UUID.randomUUID();
    Mockito.when(assignments.findEffectiveGrants(userId.toString(), Set.of(), now))
        .thenReturn(
            List.of(
                new EffectiveGrantProjection(
                    UUID.randomUUID(), "ROLE", "BAD_TYPE", "UNKNOWN", null),
                new EffectiveGrantProjection(
                    UUID.randomUUID(), "ROLE", "BAD_UNIT", "ACADEMIC_UNIT", "not-a-uuid"),
                new EffectiveGrantProjection(
                    UUID.randomUUID(), "ROLE", "SELF_KEYWORD", "SELF", "SELF"),
                new EffectiveGrantProjection(UUID.randomUUID(), "ROLE", "SELF_NULL", "SELF", null),
                new EffectiveGrantProjection(UUID.randomUUID(), "ROLE", "SELF_BLANK", "SELF", " "),
                new EffectiveGrantProjection(
                    UUID.randomUUID(), "ROLE", "SELF_UUID", "SELF", selfId.toString())));

    EffectiveAccessSummary access = service.effectiveAccess(userId, null);
    assertThat(access.capabilityCodes())
        .containsExactlyInAnyOrder("SELF_KEYWORD", "SELF_NULL", "SELF_BLANK", "SELF_UUID");
    assertThat(service.allows(userId, null, "SELF_UUID", AuthorizationScopeType.SELF, selfId))
        .isTrue();
    assertThat(service.simulateAccess(userId, null, null).grants()).hasSize(4);
  }
}
