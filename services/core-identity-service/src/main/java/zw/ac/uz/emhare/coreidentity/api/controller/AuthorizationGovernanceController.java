package zw.ac.uz.emhare.coreidentity.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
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
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CapabilityDefinition;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CapabilityGrantCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CapabilityManifestCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CreateAssignmentCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CreateRoleBundleCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CreateRoleVersionCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.ScopeSlotCommand;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRiskLevel;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationVersionPolicy;
import zw.ac.uz.emhare.coreidentity.rbac.CoreIdentityService;
import zw.ac.uz.emhare.coreidentity.rbac.CoreUserSummary;

/** System-administration API for dynamic semantic-capability roles. @author Tinashe K */
@RestController
@RequestMapping("/api/core/authorization")
public class AuthorizationGovernanceController {

  private final AuthorizationGovernanceService governanceService;
  private final AuthorizationPolicyService policyService;
  private final EmhareCurrentUserResolver currentUserResolver;
  private final CoreIdentityService coreIdentityService;
  private final AuthorizationCurrentUserProfileService currentUserProfileService;

  public AuthorizationGovernanceController(
      AuthorizationGovernanceService governanceService,
      AuthorizationPolicyService policyService,
      EmhareCurrentUserResolver currentUserResolver,
      CoreIdentityService coreIdentityService,
      AuthorizationCurrentUserProfileService currentUserProfileService) {
    this.governanceService = governanceService;
    this.policyService = policyService;
    this.currentUserResolver = currentUserResolver;
    this.coreIdentityService = coreIdentityService;
    this.currentUserProfileService = currentUserProfileService;
  }

  @GetMapping("/capabilities")
  @PreAuthorize(
      "@coreRbac.has(authentication, 'CORE_AUTHORIZATION_ROLE_MANAGE') or "
          + "@coreRbac.has(authentication, 'CORE_AUTHORIZATION_ASSIGN') or "
          + "@coreRbac.has(authentication, 'CORE_AUTHORIZATION_SYNC')")
  public List<AuthorizationCapabilitySummary> capabilities() {
    return governanceService.listCapabilities();
  }

  @PostMapping("/capability-manifests")
  @PreAuthorize("@coreRbac.has(authentication, 'CORE_AUTHORIZATION_SYNC')")
  public List<AuthorizationCapabilitySummary> registerCapabilityManifest(
      @Valid @RequestBody CapabilityManifestRequest request) {
    return governanceService.registerCapabilityManifest(
        new CapabilityManifestCommand(
            request.serviceCode(),
            request.manifestVersion(),
            request.capabilities().stream()
                .map(
                    capability ->
                        new CapabilityDefinition(
                            capability.code(),
                            capability.name(),
                            capability.description(),
                            capability.riskLevel(),
                            capability.allowedScopeTypes()))
                .toList()));
  }

  @GetMapping("/roles")
  @PreAuthorize(
      "@coreRbac.has(authentication, 'CORE_AUTHORIZATION_ROLE_MANAGE') or "
          + "@coreRbac.has(authentication, 'CORE_AUTHORIZATION_ASSIGN')")
  public List<AuthorizationRoleBundleSummary> roles() {
    return governanceService.listRoleBundles();
  }

  @GetMapping("/principals/users")
  @PreAuthorize("@coreRbac.has(authentication, 'CORE_AUTHORIZATION_ASSIGN')")
  public List<CoreUserSummary> userPrincipals() {
    return coreIdentityService.listUsers();
  }

  @GetMapping("/roles/{roleBundleId}")
  @PreAuthorize(
      "@coreRbac.has(authentication, 'CORE_AUTHORIZATION_ROLE_MANAGE') or "
          + "@coreRbac.has(authentication, 'CORE_AUTHORIZATION_ASSIGN')")
  public AuthorizationRoleBundleSummary role(@PathVariable("roleBundleId") UUID roleBundleId) {
    return governanceService.getRoleBundle(roleBundleId);
  }

  @PostMapping("/roles")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("@coreRbac.has(authentication, 'CORE_AUTHORIZATION_ROLE_MANAGE')")
  public AuthorizationRoleBundleSummary createRole(@Valid @RequestBody CreateRoleRequest request) {
    return governanceService.createRoleBundle(
        new CreateRoleBundleCommand(
            request.code(),
            request.name(),
            request.description(),
            false,
            request.changeSummary(),
            scopeSlots(request.scopeSlots()),
            grants(request.grants())));
  }

  @PostMapping("/roles/{roleBundleId}/versions")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("@coreRbac.has(authentication, 'CORE_AUTHORIZATION_ROLE_MANAGE')")
  public AuthorizationRoleVersionSummary createRoleVersion(
      @PathVariable("roleBundleId") UUID roleBundleId,
      @Valid @RequestBody CreateRoleVersionRequest request) {
    return governanceService.createRoleVersion(
        roleBundleId,
        new CreateRoleVersionCommand(
            request.changeSummary(), scopeSlots(request.scopeSlots()), grants(request.grants())));
  }

  @PostMapping("/role-versions/{roleVersionId}/submit")
  @PreAuthorize("@coreRbac.has(authentication, 'CORE_AUTHORIZATION_ROLE_MANAGE')")
  public AuthorizationApprovalSummary submitRoleVersion(
      Authentication authentication, @PathVariable("roleVersionId") UUID roleVersionId) {
    return governanceService.submitRoleVersion(roleVersionId, actorId(authentication));
  }

  @GetMapping("/assignments")
  @PreAuthorize("@coreRbac.has(authentication, 'CORE_AUTHORIZATION_ASSIGN')")
  public List<AuthorizationAssignmentSummary> assignments(
      @RequestParam(name = "principalType") AuthorizationPrincipalType principalType,
      @RequestParam(name = "principalReference") String principalReference) {
    return governanceService.listAssignments(principalType, principalReference);
  }

  @PostMapping("/assignments")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("@coreRbac.has(authentication, 'CORE_AUTHORIZATION_ASSIGN')")
  public AuthorizationAssignmentSummary requestAssignment(
      Authentication authentication, @Valid @RequestBody CreateAssignmentRequest request) {
    return governanceService.requestAssignment(
        new CreateAssignmentCommand(
            request.principalType(),
            request.principalReference(),
            request.roleBundleId(),
            request.roleVersionId(),
            request.versionPolicy(),
            request.scopeBindings(),
            request.startsAt(),
            request.endsAt()),
        actorId(authentication));
  }

  @PostMapping("/assignments/{assignmentId}/revocation")
  @PreAuthorize("@coreRbac.has(authentication, 'CORE_AUTHORIZATION_ASSIGN')")
  public AuthorizationApprovalSummary requestRevocation(
      Authentication authentication, @PathVariable("assignmentId") UUID assignmentId) {
    return governanceService.requestRevocation(assignmentId, actorId(authentication));
  }

  @GetMapping("/approvals")
  @PreAuthorize("@coreRbac.has(authentication, 'CORE_AUTHORIZATION_APPROVE')")
  public List<AuthorizationApprovalSummary> approvals() {
    return governanceService.listPendingApprovals();
  }

  @PostMapping("/approvals/{approvalRequestId}/decision")
  @PreAuthorize("@coreRbac.has(authentication, 'CORE_AUTHORIZATION_APPROVE')")
  public AuthorizationApprovalSummary decideApproval(
      Authentication authentication,
      @PathVariable("approvalRequestId") UUID approvalRequestId,
      @Valid @RequestBody ApprovalDecisionRequest request) {
    return governanceService.decideApproval(
        approvalRequestId, actorId(authentication), request.approved(), request.comment());
  }

  @GetMapping("/effective-access/me")
  public EffectiveAccessSummary myEffectiveAccess(Authentication authentication) {
    return currentUserProfileService.effectiveAccess(currentUser(authentication), authentication);
  }

  @GetMapping("/effective-access/{userId}")
  @PreAuthorize(
      "@coreRbac.has(authentication, 'CORE_AUTHORIZATION_ROLE_MANAGE') or "
          + "@coreRbac.has(authentication, 'CORE_AUTHORIZATION_ASSIGN')")
  public EffectiveAccessSummary effectiveAccess(
      @PathVariable("userId") UUID userId,
      @RequestParam(name = "group", required = false) Set<String> groups) {
    return policyService.effectiveAccess(userId, groups == null ? Set.of() : groups);
  }

  @PostMapping("/effective-access/simulations")
  @PreAuthorize(
      "@coreRbac.has(authentication, 'CORE_AUTHORIZATION_ROLE_MANAGE') or "
          + "@coreRbac.has(authentication, 'CORE_AUTHORIZATION_ASSIGN')")
  public EffectiveAccessSummary simulateEffectiveAccess(
      @Valid @RequestBody EffectiveAccessSimulationRequest request) {
    Set<String> groups = request.groups() == null ? Set.of() : request.groups();
    return policyService.simulateAccess(
        request.userId(),
        groups,
        governanceService.hypotheticalGrants(
            request.roleBundleId(), request.roleVersionId(), request.scopeBindings()));
  }

  @GetMapping("/keycloak-sync")
  @PreAuthorize("@coreRbac.has(authentication, 'CORE_AUTHORIZATION_SYNC')")
  public List<AuthorizationSyncSummary> keycloakSync() {
    return governanceService.listSyncEvents();
  }

  @PostMapping("/keycloak-sync/{syncEventId}/retry")
  @PreAuthorize("@coreRbac.has(authentication, 'CORE_AUTHORIZATION_SYNC')")
  public AuthorizationSyncSummary retryKeycloakSync(@PathVariable("syncEventId") UUID syncEventId) {
    return governanceService.retrySync(syncEventId);
  }

  private List<ScopeSlotCommand> scopeSlots(List<ScopeSlotRequest> requests) {
    return requests.stream()
        .map(
            request ->
                new ScopeSlotCommand(
                    request.slotKey(),
                    request.scopeType(),
                    request.required(),
                    request.description()))
        .toList();
  }

  private List<CapabilityGrantCommand> grants(List<CapabilityGrantRequest> requests) {
    return requests.stream()
        .map(
            request -> new CapabilityGrantCommand(request.capabilityCode(), request.scopeSlotKey()))
        .toList();
  }

  private UUID actorId(Authentication authentication) {
    return currentUser(authentication).auditUserId();
  }

  private EmhareCurrentUser currentUser(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."));
  }

  public record CapabilityManifestRequest(
      @NotBlank String serviceCode,
      @NotBlank String manifestVersion,
      @NotEmpty List<@Valid CapabilityRequest> capabilities) {}

  public record CapabilityRequest(
      @NotBlank String code,
      @NotBlank String name,
      @NotBlank String description,
      @NotNull AuthorizationRiskLevel riskLevel,
      @NotEmpty Set<AuthorizationScopeType> allowedScopeTypes) {}

  public record ScopeSlotRequest(
      @NotBlank String slotKey,
      @NotNull AuthorizationScopeType scopeType,
      boolean required,
      String description) {}

  public record CapabilityGrantRequest(
      @NotBlank String capabilityCode, @NotBlank String scopeSlotKey) {}

  public record CreateRoleRequest(
      @NotBlank String code,
      @NotBlank String name,
      String description,
      @NotBlank String changeSummary,
      @NotEmpty List<@Valid ScopeSlotRequest> scopeSlots,
      @NotEmpty List<@Valid CapabilityGrantRequest> grants) {}

  public record CreateRoleVersionRequest(
      @NotBlank String changeSummary,
      @NotEmpty List<@Valid ScopeSlotRequest> scopeSlots,
      @NotEmpty List<@Valid CapabilityGrantRequest> grants) {}

  public record CreateAssignmentRequest(
      @NotNull AuthorizationPrincipalType principalType,
      @NotBlank String principalReference,
      @NotNull UUID roleBundleId,
      UUID roleVersionId,
      @NotNull AuthorizationVersionPolicy versionPolicy,
      @NotNull Map<String, String> scopeBindings,
      Instant startsAt,
      Instant endsAt) {}

  public record ApprovalDecisionRequest(boolean approved, String comment) {}

  public record EffectiveAccessSimulationRequest(
      @NotNull UUID userId,
      Set<String> groups,
      @NotNull UUID roleBundleId,
      UUID roleVersionId,
      @NotNull Map<String, String> scopeBindings) {}
}
