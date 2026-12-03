package zw.ac.uz.emhare.coreidentity.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.core.Authentication;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.coreidentity.api.controller.AuthorizationGovernanceController.ApprovalDecisionRequest;
import zw.ac.uz.emhare.coreidentity.api.controller.AuthorizationGovernanceController.CapabilityGrantRequest;
import zw.ac.uz.emhare.coreidentity.api.controller.AuthorizationGovernanceController.CapabilityManifestRequest;
import zw.ac.uz.emhare.coreidentity.api.controller.AuthorizationGovernanceController.CapabilityRequest;
import zw.ac.uz.emhare.coreidentity.api.controller.AuthorizationGovernanceController.CreateAssignmentRequest;
import zw.ac.uz.emhare.coreidentity.api.controller.AuthorizationGovernanceController.CreateRoleRequest;
import zw.ac.uz.emhare.coreidentity.api.controller.AuthorizationGovernanceController.CreateRoleVersionRequest;
import zw.ac.uz.emhare.coreidentity.api.controller.AuthorizationGovernanceController.EffectiveAccessSimulationRequest;
import zw.ac.uz.emhare.coreidentity.api.controller.AuthorizationGovernanceController.ScopeSlotRequest;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationApprovalSummary;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationAssignmentSummary;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationCapabilitySummary;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationCurrentUserProfileService;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationGovernanceService;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationPolicyService;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationRoleBundleSummary;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationRoleVersionSummary;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationSyncSummary;
import zw.ac.uz.emhare.coreidentity.authorization.EffectiveAccessSummary;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CapabilityManifestCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CreateAssignmentCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CreateRoleBundleCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CreateRoleVersionCommand;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPermissionGroup;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRiskLevel;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationVersionPolicy;
import zw.ac.uz.emhare.coreidentity.rbac.CoreIdentityService;
import zw.ac.uz.emhare.coreidentity.rbac.CoreUserSummary;

/**
 * HTTP command mapping and actor-resolution coverage for governed authorization. @author Tinashe K
 */
class AuthorizationGovernanceControllerTest {

  private final AuthorizationGovernanceService governanceService =
      mock(AuthorizationGovernanceService.class);
  private final AuthorizationPolicyService policyService = mock(AuthorizationPolicyService.class);
  private final EmhareCurrentUserResolver currentUserResolver =
      mock(EmhareCurrentUserResolver.class);
  private final CoreIdentityService coreIdentityService = mock(CoreIdentityService.class);
  private final AuthorizationCurrentUserProfileService currentUserProfileService =
      mock(AuthorizationCurrentUserProfileService.class);
  private final Authentication authentication = mock(Authentication.class);
  private final UUID actorId = UUID.randomUUID();
  private final EmhareCurrentUser currentUser =
      new EmhareCurrentUser(
          UUID.randomUUID(), actorId, "admin@uz.ac.zw", "admin", "Administrator", Set.of());

  private AuthorizationGovernanceController controller;

  @BeforeEach
  void setUp() {
    controller =
        new AuthorizationGovernanceController(
            governanceService,
            policyService,
            currentUserResolver,
            coreIdentityService,
            currentUserProfileService);
    when(currentUserResolver.fromAuthentication(authentication))
        .thenReturn(Optional.of(currentUser));
  }

  @Test
  void mapsCapabilityRoleAndPrincipalQueries() {
    UUID capabilityId = UUID.randomUUID();
    UUID roleBundleId = UUID.randomUUID();
    AuthorizationCapabilitySummary capability =
        new AuthorizationCapabilitySummary(
            capabilityId,
            "ADMISSIONS_APPLICATION_REVIEW",
            "ADMISSIONS",
            "Review applications",
            "Review assigned applications.",
            "ELEVATED",
            Set.of("ACADEMIC_UNIT"),
            List.of(new AuthorizationPermissionGroup("ADMISSIONS_APPLICATIONS", "Applications")),
            "2026.09.01",
            true,
            Instant.parse("2026-09-01T08:00:00Z"));
    AuthorizationRoleBundleSummary role =
        new AuthorizationRoleBundleSummary(
            roleBundleId,
            "ACADEMIC_UNIT_STAFF",
            "Academic unit staff",
            "Reviews assigned applications.",
            "ACTIVE",
            false,
            null,
            List.of());
    CoreUserSummary user =
        new CoreUserSummary(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "lecturer",
            "lecturer@uz.ac.zw",
            null,
            "Lecturer",
            "ACTIVE",
            null);
    when(governanceService.listCapabilities()).thenReturn(List.of(capability));
    when(governanceService.listRoleBundles()).thenReturn(List.of(role));
    when(governanceService.getRoleBundle(roleBundleId)).thenReturn(role);
    when(coreIdentityService.listUsers()).thenReturn(List.of(user));

    assertThat(controller.capabilities()).containsExactly(capability);
    assertThat(controller.roles()).containsExactly(role);
    assertThat(controller.role(roleBundleId)).isSameAs(role);
    assertThat(controller.userPrincipals()).containsExactly(user);

    CapabilityManifestRequest manifestRequest =
        new CapabilityManifestRequest(
            "ADMISSIONS",
            "2026.09.01",
            List.of(
                new CapabilityRequest(
                    "ADMISSIONS_APPLICATION_REVIEW",
                    "Review applications",
                    "Review assigned applications.",
                    AuthorizationRiskLevel.ELEVATED,
                    Set.of(AuthorizationScopeType.ACADEMIC_UNIT))));
    when(governanceService.registerCapabilityManifest(any())).thenReturn(List.of(capability));
    assertThat(controller.registerCapabilityManifest(manifestRequest)).containsExactly(capability);
    ArgumentCaptor<CapabilityManifestCommand> manifest =
        ArgumentCaptor.forClass(CapabilityManifestCommand.class);
    verify(governanceService).registerCapabilityManifest(manifest.capture());
    assertThat(manifest.getValue().capabilities().getFirst().allowedScopeTypes())
        .containsExactly(AuthorizationScopeType.ACADEMIC_UNIT);
  }

  @Test
  void mapsRoleVersionAndAssignmentCommandsWithTheAuthenticatedActor() {
    UUID roleBundleId = UUID.randomUUID();
    UUID roleVersionId = UUID.randomUUID();
    UUID assignmentId = UUID.randomUUID();
    Instant startsAt = Instant.parse("2026-09-02T00:00:00Z");
    Instant endsAt = Instant.parse("2027-09-02T00:00:00Z");
    ScopeSlotRequest scope =
        new ScopeSlotRequest(
            "academicUnit", AuthorizationScopeType.ACADEMIC_UNIT, true, "Owning unit");
    CapabilityGrantRequest grant =
        new CapabilityGrantRequest("ADMISSIONS_APPLICATION_REVIEW", "academicUnit");
    AuthorizationRoleBundleSummary role =
        new AuthorizationRoleBundleSummary(
            roleBundleId,
            "ACADEMIC_UNIT_STAFF",
            "Academic unit staff",
            null,
            "DRAFT",
            false,
            null,
            List.of());
    AuthorizationRoleVersionSummary version =
        new AuthorizationRoleVersionSummary(
            roleVersionId,
            2,
            "DRAFT",
            "Add workflow task access",
            null,
            null,
            null,
            null,
            null,
            "checksum",
            List.of(),
            List.of());
    when(governanceService.createRoleBundle(any())).thenReturn(role);
    when(governanceService.createRoleVersion(eq(roleBundleId), any())).thenReturn(version);

    assertThat(
            controller.createRole(
                new CreateRoleRequest(
                    "ACADEMIC_UNIT_STAFF",
                    "Academic unit staff",
                    "Reviews assigned applications.",
                    "Initial role",
                    List.of(scope),
                    List.of(grant))))
        .isSameAs(role);
    assertThat(
            controller.createRoleVersion(
                roleBundleId,
                new CreateRoleVersionRequest(
                    "Add workflow task access", List.of(scope), List.of(grant))))
        .isSameAs(version);
    ArgumentCaptor<CreateRoleBundleCommand> createRole =
        ArgumentCaptor.forClass(CreateRoleBundleCommand.class);
    ArgumentCaptor<CreateRoleVersionCommand> createVersion =
        ArgumentCaptor.forClass(CreateRoleVersionCommand.class);
    verify(governanceService).createRoleBundle(createRole.capture());
    verify(governanceService).createRoleVersion(eq(roleBundleId), createVersion.capture());
    assertThat(createRole.getValue().scopeSlots().getFirst().slotKey()).isEqualTo("academicUnit");
    assertThat(createVersion.getValue().grants().getFirst().capabilityCode())
        .isEqualTo("ADMISSIONS_APPLICATION_REVIEW");

    AuthorizationApprovalSummary approval = approvalSummary(UUID.randomUUID(), roleVersionId);
    when(governanceService.submitRoleVersion(roleVersionId, actorId)).thenReturn(approval);
    assertThat(controller.submitRoleVersion(authentication, roleVersionId)).isSameAs(approval);

    AuthorizationAssignmentSummary assignment =
        new AuthorizationAssignmentSummary(
            assignmentId,
            "USER",
            "lecturer@uz.ac.zw",
            roleBundleId,
            "ACADEMIC_UNIT_STAFF",
            "Academic unit staff",
            roleVersionId,
            "PINNED",
            Map.of("academicUnit", UUID.randomUUID().toString()),
            startsAt,
            endsAt,
            "PENDING_APPROVAL",
            actorId,
            null);
    CreateAssignmentRequest request =
        new CreateAssignmentRequest(
            AuthorizationPrincipalType.USER,
            "lecturer@uz.ac.zw",
            roleBundleId,
            roleVersionId,
            AuthorizationVersionPolicy.PINNED,
            assignment.scopeBindings(),
            startsAt,
            endsAt);
    when(governanceService.requestAssignment(any(), eq(actorId))).thenReturn(assignment);
    when(governanceService.listAssignments(AuthorizationPrincipalType.USER, "lecturer@uz.ac.zw"))
        .thenReturn(List.of(assignment));
    assertThat(controller.requestAssignment(authentication, request)).isSameAs(assignment);
    assertThat(controller.assignments(AuthorizationPrincipalType.USER, "lecturer@uz.ac.zw"))
        .containsExactly(assignment);
    ArgumentCaptor<CreateAssignmentCommand> assignmentCommand =
        ArgumentCaptor.forClass(CreateAssignmentCommand.class);
    verify(governanceService).requestAssignment(assignmentCommand.capture(), eq(actorId));
    assertThat(assignmentCommand.getValue().versionPolicy())
        .isEqualTo(AuthorizationVersionPolicy.PINNED);

    when(governanceService.requestRevocation(assignmentId, actorId)).thenReturn(approval);
    assertThat(controller.requestRevocation(authentication, assignmentId)).isSameAs(approval);
  }

  @Test
  void mapsApprovalsEffectiveAccessSimulationAndSyncOperations() {
    UUID userId = UUID.randomUUID();
    UUID roleBundleId = UUID.randomUUID();
    UUID approvalId = UUID.randomUUID();
    UUID syncId = UUID.randomUUID();
    AuthorizationApprovalSummary approval = approvalSummary(approvalId, roleBundleId);
    EffectiveAccessSummary access = new EffectiveAccessSummary(userId, List.of(), List.of(), 4L);
    AuthorizationSyncSummary sync =
        new AuthorizationSyncSummary(
            syncId,
            "ASSIGNMENT",
            UUID.randomUUID(),
            "UPSERT",
            "FAILED",
            2,
            Instant.parse("2026-09-01T09:00:00Z"),
            "Temporary Keycloak failure");
    when(governanceService.listPendingApprovals()).thenReturn(List.of(approval));
    when(governanceService.decideApproval(approvalId, actorId, true, "Approved"))
        .thenReturn(approval);
    assertThat(controller.approvals()).containsExactly(approval);
    assertThat(
            controller.decideApproval(
                authentication, approvalId, new ApprovalDecisionRequest(true, "Approved")))
        .isSameAs(approval);

    when(currentUserProfileService.effectiveAccess(currentUser, authentication)).thenReturn(access);
    assertThat(controller.myEffectiveAccess(authentication)).isSameAs(access);
    when(policyService.effectiveAccess(userId, Set.of())).thenReturn(access);
    assertThat(controller.effectiveAccess(userId, null)).isSameAs(access);
    when(policyService.effectiveAccess(userId, Set.of("/Admissions/Reviewers"))).thenReturn(access);
    assertThat(controller.effectiveAccess(userId, Set.of("/Admissions/Reviewers")))
        .isSameAs(access);

    Map<String, String> bindings = Map.of("institution", "institution");
    when(governanceService.hypotheticalGrants(roleBundleId, null, bindings)).thenReturn(List.of());
    when(policyService.simulateAccess(userId, Set.of(), List.of())).thenReturn(access);
    assertThat(
            controller.simulateEffectiveAccess(
                new EffectiveAccessSimulationRequest(userId, null, roleBundleId, null, bindings)))
        .isSameAs(access);
    when(policyService.simulateAccess(userId, Set.of("/Admissions/Reviewers"), List.of()))
        .thenReturn(access);
    assertThat(
            controller.simulateEffectiveAccess(
                new EffectiveAccessSimulationRequest(
                    userId, Set.of("/Admissions/Reviewers"), roleBundleId, null, bindings)))
        .isSameAs(access);

    when(governanceService.listSyncEvents()).thenReturn(List.of(sync));
    when(governanceService.retrySync(syncId)).thenReturn(sync);
    assertThat(controller.keycloakSync()).containsExactly(sync);
    assertThat(controller.retryKeycloakSync(syncId)).isSameAs(sync);
  }

  @Test
  void rejectsActorRequiredCommandsWhenAuthenticationCannotBeResolved() {
    UUID roleVersionId = UUID.randomUUID();
    when(currentUserResolver.fromAuthentication(authentication)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> controller.submitRoleVersion(authentication, roleVersionId))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("Authenticated user is required.");
  }

  private AuthorizationApprovalSummary approvalSummary(UUID approvalId, UUID targetId) {
    return new AuthorizationApprovalSummary(
        approvalId,
        "ROLE_VERSION",
        targetId,
        "PUBLISH",
        "PENDING",
        actorId,
        Instant.parse("2026-09-01T08:00:00Z"),
        null,
        null,
        Map.of());
  }
}
