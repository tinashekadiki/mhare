package zw.ac.uz.emhare.coreidentity.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CapabilityManifestCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CreateAssignmentCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CreateRoleBundleCommand;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationApprovalRequest;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationAssignment;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationCapability;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleBundle;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleScopeSlot;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleVersion;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleVersionGrant;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationVersionPolicy;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationApprovalRequestRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationAssignmentRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationCapabilityRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationKeycloakSyncEventRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationPermissionEpochRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationRoleBundleRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationRoleScopeSlotRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationRoleVersionGrantRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationRoleVersionRepository;

/** Branch-level service behavior for governed dynamic authorization. @author Tinashe K */
class AuthorizationGovernanceServiceBranchTest {
  private static final Instant NOW = Instant.parse("2026-09-02T08:00:00Z");

  private AuthorizationCapabilityRepository capabilities;
  private AuthorizationRoleBundleRepository bundles;
  private AuthorizationRoleVersionRepository versions;
  private AuthorizationRoleScopeSlotRepository slots;
  private AuthorizationRoleVersionGrantRepository grants;
  private AuthorizationAssignmentRepository assignments;
  private AuthorizationApprovalRequestRepository approvals;
  private AuthorizationGovernanceService service;

  @BeforeEach
  void setUp() {
    capabilities = mock(AuthorizationCapabilityRepository.class);
    bundles = mock(AuthorizationRoleBundleRepository.class);
    versions = mock(AuthorizationRoleVersionRepository.class);
    slots = mock(AuthorizationRoleScopeSlotRepository.class);
    grants = mock(AuthorizationRoleVersionGrantRepository.class);
    assignments = mock(AuthorizationAssignmentRepository.class);
    approvals = mock(AuthorizationApprovalRequestRepository.class);
    service =
        new AuthorizationGovernanceService(
            capabilities,
            bundles,
            versions,
            slots,
            grants,
            assignments,
            approvals,
            mock(AuthorizationPermissionEpochRepository.class),
            mock(AuthorizationKeycloakSyncEventRepository.class),
            mock(DirectAssignments.class),
            Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void nullAndBlankGovernanceInputsFailWithStableValidationInsteadOfPartialWrites() {
    assertThatThrownBy(
            () ->
                service.registerCapabilityManifest(
                    new CapabilityManifestCommand("ADMISSIONS", "1", null)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("cannot be empty");
    assertThatThrownBy(
            () ->
                service.createRoleBundle(
                    new CreateRoleBundleCommand(
                        null, "Role", null, false, "Initial version", List.of(), List.of())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Code is required");
    assertThatThrownBy(
            () ->
                service.createRoleBundle(
                    new CreateRoleBundleCommand(
                        " ", "Role", null, false, "Initial version", List.of(), List.of())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Code is required");

    when(bundles.findByCode("EMPTY_ROLE")).thenReturn(Optional.empty());
    when(bundles.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    assertThatThrownBy(
            () ->
                service.createRoleBundle(
                    new CreateRoleBundleCommand(
                        "EMPTY_ROLE", "Role", null, false, "Initial version", null, null)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("scope slot");
  }

  @Test
  void submissionRequiresBothPersistedScopesAndCapabilityGrants() {
    UUID versionId = UUID.randomUUID();
    AuthorizationRoleVersion version = mock(AuthorizationRoleVersion.class);
    when(versions.findById(versionId)).thenReturn(Optional.of(version));
    when(slots.findByRoleVersionIdAndDeletedAtIsNullOrderBySlotKeyAsc(versionId))
        .thenReturn(List.of());
    when(grants.findByRoleVersionIdAndDeletedAtIsNull(versionId))
        .thenReturn(List.of(mock(AuthorizationRoleVersionGrant.class)));
    assertThatThrownBy(() -> service.submitRoleVersion(versionId, UUID.randomUUID()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("requires scopes and capabilities");

    when(slots.findByRoleVersionIdAndDeletedAtIsNullOrderBySlotKeyAsc(versionId))
        .thenReturn(List.of(mock(AuthorizationRoleScopeSlot.class)));
    when(grants.findByRoleVersionIdAndDeletedAtIsNull(versionId)).thenReturn(List.of());
    assertThatThrownBy(() -> service.submitRoleVersion(versionId, UUID.randomUUID()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("requires scopes and capabilities");
  }

  @Test
  void hypotheticalAccessHandlesInstitutionOptionalAndSelfBindingVariants() {
    UUID bundleId = UUID.randomUUID();
    UUID versionId = UUID.randomUUID();
    AuthorizationRoleBundle bundle = mock(AuthorizationRoleBundle.class);
    AuthorizationRoleVersion version = mock(AuthorizationRoleVersion.class);
    when(bundle.getId()).thenReturn(bundleId);
    when(bundle.getCode()).thenReturn("MIXED_ROLE");
    when(bundle.getCurrentPublishedVersionId()).thenReturn(versionId);
    when(version.getRoleBundle()).thenReturn(bundle);
    when(bundles.findById(bundleId)).thenReturn(Optional.of(bundle));
    when(versions.findById(versionId)).thenReturn(Optional.of(version));

    AuthorizationRoleScopeSlot institution =
        slot("institution", AuthorizationScopeType.INSTITUTION, true);
    AuthorizationRoleVersionGrant institutionGrant = grant(institution, "REVIEW_ALL");
    when(slots.findByRoleVersionIdAndDeletedAtIsNullOrderBySlotKeyAsc(versionId))
        .thenReturn(List.of(institution));
    when(grants.findByRoleVersionIdAndDeletedAtIsNull(versionId))
        .thenReturn(List.of(institutionGrant));
    assertThat(service.hypotheticalGrants(bundleId, null, null).getFirst().scopeId()).isNull();

    AuthorizationRoleScopeSlot faculty =
        slot("faculty", AuthorizationScopeType.ACADEMIC_UNIT, false);
    AuthorizationRoleVersionGrant facultyGrant = grant(faculty, "REVIEW_FACULTY");
    when(slots.findByRoleVersionIdAndDeletedAtIsNullOrderBySlotKeyAsc(versionId))
        .thenReturn(List.of(faculty));
    when(grants.findByRoleVersionIdAndDeletedAtIsNull(versionId)).thenReturn(List.of(facultyGrant));
    assertThat(service.hypotheticalGrants(bundleId, versionId, Map.of()).getFirst().scopeId())
        .isNull();
    assertThat(
            service
                .hypotheticalGrants(bundleId, versionId, Map.of("faculty", " "))
                .getFirst()
                .scopeId())
        .isNull();
    assertThat(
            service
                .hypotheticalGrants(bundleId, versionId, Map.of("faculty", "SELF"))
                .getFirst()
                .scopeId())
        .isNull();
    UUID facultyId = UUID.randomUUID();
    assertThat(
            service
                .hypotheticalGrants(bundleId, versionId, Map.of("faculty", facultyId.toString()))
                .getFirst()
                .scopeId())
        .isEqualTo(facultyId);

    AuthorizationRoleScopeSlot requiredFaculty =
        slot("requiredFaculty", AuthorizationScopeType.ACADEMIC_UNIT, true);
    when(slots.findByRoleVersionIdAndDeletedAtIsNullOrderBySlotKeyAsc(versionId))
        .thenReturn(List.of(requiredFaculty));
    assertThatThrownBy(() -> service.hypotheticalGrants(bundleId, versionId, Map.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("requiredFaculty");
  }

  @Test
  void assignmentsResolvePinnedAndFloatingVersionsAndRejectInvalidVersionSelection() {
    UUID bundleId = UUID.randomUUID();
    UUID versionId = UUID.randomUUID();
    AuthorizationRoleBundle bundle = mock(AuthorizationRoleBundle.class);
    AuthorizationRoleVersion version = mock(AuthorizationRoleVersion.class);
    when(bundle.getId()).thenReturn(bundleId);
    when(bundle.getCode()).thenReturn("OPERATIONS_ROLE");
    when(bundle.getName()).thenReturn("Operations role");
    when(bundle.getCurrentPublishedVersionId()).thenReturn(versionId);
    when(version.getId()).thenReturn(versionId);
    when(version.getRoleBundle()).thenReturn(bundle);
    when(version.isPublished()).thenReturn(true);
    when(bundles.findById(bundleId)).thenReturn(Optional.of(bundle));
    when(versions.findById(versionId)).thenReturn(Optional.of(version));
    when(slots.findByRoleVersionIdAndDeletedAtIsNullOrderBySlotKeyAsc(versionId))
        .thenReturn(List.of());
    when(assignments.save(any(AuthorizationAssignment.class)))
        .thenAnswer(
            invocation -> {
              AuthorizationAssignment assignment = invocation.getArgument(0);
              ReflectionTestUtils.setField(assignment, "id", UUID.randomUUID());
              return assignment;
            });
    when(approvals.save(any(AuthorizationApprovalRequest.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    AuthorizationAssignmentSummary pinned =
        service.requestAssignment(
            new CreateAssignmentCommand(
                AuthorizationPrincipalType.USER,
                UUID.randomUUID().toString(),
                bundleId,
                versionId,
                AuthorizationVersionPolicy.PINNED,
                Map.of(),
                NOW.plusSeconds(10),
                null),
            UUID.randomUUID());
    assertThat(pinned.roleVersionId()).isEqualTo(versionId);

    AuthorizationAssignmentSummary floating =
        service.requestAssignment(
            new CreateAssignmentCommand(
                AuthorizationPrincipalType.GROUP,
                "/registry",
                bundleId,
                null,
                AuthorizationVersionPolicy.FLOATING,
                Map.of(),
                null,
                null),
            UUID.randomUUID());
    assertThat(floating.roleVersionId()).isNull();
    assertThat(floating.startsAt()).isEqualTo(NOW);

    when(bundle.getCurrentPublishedVersionId()).thenReturn(null);
    assertThatThrownBy(
            () ->
                service.requestAssignment(
                    new CreateAssignmentCommand(
                        AuthorizationPrincipalType.USER,
                        "user",
                        bundleId,
                        null,
                        AuthorizationVersionPolicy.FLOATING,
                        Map.of(),
                        null,
                        null),
                    UUID.randomUUID()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("no published version");

    when(bundle.getCurrentPublishedVersionId()).thenReturn(versionId);
    AuthorizationRoleBundle otherBundle = mock(AuthorizationRoleBundle.class);
    when(otherBundle.getId()).thenReturn(UUID.randomUUID());
    when(version.getRoleBundle()).thenReturn(otherBundle);
    assertThatThrownBy(
            () ->
                service.requestAssignment(
                    new CreateAssignmentCommand(
                        AuthorizationPrincipalType.USER,
                        "user",
                        bundleId,
                        null,
                        AuthorizationVersionPolicy.FLOATING,
                        Map.of(),
                        null,
                        null),
                    UUID.randomUUID()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("not a published bundle version");

    when(version.getRoleBundle()).thenReturn(bundle);
    when(version.isPublished()).thenReturn(false);
    assertThatThrownBy(
            () ->
                service.requestAssignment(
                    new CreateAssignmentCommand(
                        AuthorizationPrincipalType.USER,
                        "user",
                        bundleId,
                        null,
                        AuthorizationVersionPolicy.FLOATING,
                        Map.of(),
                        null,
                        null),
                    UUID.randomUUID()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("not a published bundle version");
  }

  @Test
  void unsupportedApprovalTargetAndDeclinedRevocationFailClosed() {
    UUID approvalId = UUID.randomUUID();
    AuthorizationApprovalRequest unsupported = mock(AuthorizationApprovalRequest.class);
    when(unsupported.getTargetType()).thenReturn("UNSUPPORTED");
    when(approvals.findById(approvalId)).thenReturn(Optional.of(unsupported));
    assertThatThrownBy(
            () -> service.decideApproval(approvalId, UUID.randomUUID(), true, "Reviewed"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Unsupported authorization approval target");

    UUID revocationId = UUID.randomUUID();
    UUID assignmentId = UUID.randomUUID();
    AuthorizationApprovalRequest revocation = mock(AuthorizationApprovalRequest.class);
    when(revocation.getTargetType()).thenReturn("REVOCATION");
    when(revocation.getTargetId()).thenReturn(assignmentId);
    when(revocation.getStatus()).thenReturn(AuthorizationApprovalRequest.Status.PENDING);
    when(revocation.getRequestSnapshot()).thenReturn(Map.of());
    when(approvals.findById(revocationId)).thenReturn(Optional.of(revocation));
    when(assignments.findByIdAndDeletedAtIsNull(assignmentId))
        .thenReturn(Optional.of(mock(AuthorizationAssignment.class)));

    AuthorizationApprovalSummary result =
        service.decideApproval(
            revocationId, UUID.randomUUID(), false, "Revocation was not justified.");
    assertThat(result.status()).isEqualTo("PENDING");
  }

  private AuthorizationRoleScopeSlot slot(
      String key, AuthorizationScopeType scopeType, boolean required) {
    AuthorizationRoleScopeSlot slot = mock(AuthorizationRoleScopeSlot.class);
    when(slot.getId()).thenReturn(UUID.randomUUID());
    when(slot.getSlotKey()).thenReturn(key);
    when(slot.getScopeType()).thenReturn(scopeType);
    when(slot.isRequired()).thenReturn(required);
    return slot;
  }

  private AuthorizationRoleVersionGrant grant(
      AuthorizationRoleScopeSlot slot, String capabilityCode) {
    AuthorizationRoleVersionGrant grant = mock(AuthorizationRoleVersionGrant.class);
    AuthorizationCapability capability = mock(AuthorizationCapability.class);
    when(capability.getCode()).thenReturn(capabilityCode);
    when(grant.getCapability()).thenReturn(capability);
    when(grant.getScopeSlot()).thenReturn(slot);
    return grant;
  }
}
