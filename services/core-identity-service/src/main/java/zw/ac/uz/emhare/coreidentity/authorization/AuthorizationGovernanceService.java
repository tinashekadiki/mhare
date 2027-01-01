package zw.ac.uz.emhare.coreidentity.authorization;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.MakerCheckerEntity;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CapabilityDefinition;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CapabilityGrantCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CapabilityManifestCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CreateAssignmentCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CreateRoleBundleCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CreateRoleVersionCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.ScopeSlotCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.UserAssignmentChanges;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationApprovalRequest;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationAssignment;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationAssignmentStatus;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationCapability;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationKeycloakSyncEvent;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPermissionEpoch;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleBundle;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleScopeSlot;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleStatus;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleVersion;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleVersionGrant;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleVersionStatus;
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

/**
 * Transactional lifecycle for capability manifests, role versions, and assignments. @author Tinashe
 * K
 */
@Service
public class AuthorizationGovernanceService {

  private static final String ROLE_VERSION_TARGET = "ROLE_VERSION";
  private static final String ASSIGNMENT_TARGET = "ASSIGNMENT";
  private static final String REVOCATION_TARGET = "REVOCATION";
  private static final String PUBLISH_ACTION = "PUBLISH_ROLE_VERSION";
  private static final String EDIT_ACTION = "EDIT_ASSIGNMENT";
  private static final String ASSIGN_ACTION = "ACTIVATE_ASSIGNMENT";
  private static final String REVOKE_ACTION = "REVOKE_ASSIGNMENT";

  private final AuthorizationCapabilityRepository capabilityRepository;
  private final AuthorizationRoleBundleRepository roleBundleRepository;
  private final AuthorizationRoleVersionRepository roleVersionRepository;
  private final AuthorizationRoleScopeSlotRepository scopeSlotRepository;
  private final AuthorizationRoleVersionGrantRepository grantRepository;
  private final AuthorizationAssignmentRepository assignmentRepository;
  private final AuthorizationApprovalRequestRepository approvalRequestRepository;
  private final AuthorizationPermissionEpochRepository permissionEpochRepository;
  private final AuthorizationKeycloakSyncEventRepository syncEventRepository;
  private final DirectAssignments directAssignments;
  private final Clock clock;
  private boolean automaticProvisioningApproval;

  public AuthorizationGovernanceService(
      AuthorizationCapabilityRepository capabilityRepository,
      AuthorizationRoleBundleRepository roleBundleRepository,
      AuthorizationRoleVersionRepository roleVersionRepository,
      AuthorizationRoleScopeSlotRepository scopeSlotRepository,
      AuthorizationRoleVersionGrantRepository grantRepository,
      AuthorizationAssignmentRepository assignmentRepository,
      AuthorizationApprovalRequestRepository approvalRequestRepository,
      AuthorizationPermissionEpochRepository permissionEpochRepository,
      AuthorizationKeycloakSyncEventRepository syncEventRepository,
      DirectAssignments directAssignments,
      Clock clock) {
    this.directAssignments = directAssignments;
    this.capabilityRepository = capabilityRepository;
    this.roleBundleRepository = roleBundleRepository;
    this.roleVersionRepository = roleVersionRepository;
    this.scopeSlotRepository = scopeSlotRepository;
    this.grantRepository = grantRepository;
    this.assignmentRepository = assignmentRepository;
    this.approvalRequestRepository = approvalRequestRepository;
    this.permissionEpochRepository = permissionEpochRepository;
    this.syncEventRepository = syncEventRepository;
    this.clock = clock;
  }

  /** Enables automatic approval during provisioning by an authenticated Sysadmin. */
  @org.springframework.beans.factory.annotation.Autowired
  void configureSelfApproval(
      @org.springframework.beans.factory.annotation.Value(
              "${emhare.authorization.allow-self-approval:false}")
          boolean allowed) {
    this.automaticProvisioningApproval = allowed;
  }

  @Transactional
  public List<AuthorizationCapabilitySummary> registerCapabilityManifest(
      CapabilityManifestCommand command) {
    String serviceCode = normalizeCode(command.serviceCode());
    String manifestVersion = requireText(command.manifestVersion(), "Manifest version");
    if (command.capabilities() == null || command.capabilities().isEmpty()) {
      throw new IllegalArgumentException("A capability manifest cannot be empty.");
    }
    Set<String> receivedCodes = new LinkedHashSet<>();
    Instant now = clock.instant();
    for (CapabilityDefinition definition : command.capabilities()) {
      String code = normalizeCode(definition.code());
      if (!receivedCodes.add(code)) {
        throw new IllegalArgumentException("Capability codes must be unique within a manifest.");
      }
      AuthorizationCapability capability =
          capabilityRepository
              .findByCode(code)
              .orElseGet(
                  () ->
                      new AuthorizationCapability(
                          code,
                          serviceCode,
                          definition.name(),
                          definition.description(),
                          definition.riskLevel(),
                          definition.allowedScopeTypes(),
                          manifestVersion,
                          now));
      if (!capability.getServiceCode().equals(serviceCode)) {
        throw new IllegalStateException(
            "Capability " + code + " is owned by " + capability.getServiceCode() + ".");
      }
      capability.refresh(
          serviceCode,
          definition.name(),
          definition.description(),
          definition.riskLevel(),
          definition.allowedScopeTypes(),
          manifestVersion,
          true,
          now);
      capability.assignGroups(definition.groups());
      AuthorizationCapability saved = capabilityRepository.save(capability);
      enqueuePermissionProjection(saved, now);
    }
    for (AuthorizationCapability existing :
        capabilityRepository.findByServiceCodeAndDeletedAtIsNull(serviceCode)) {
      if (!receivedCodes.contains(existing.getCode())) {
        existing.refresh(
            existing.getServiceCode(),
            existing.getName(),
            existing.getDescription(),
            existing.getRiskLevel(),
            scopeTypes(existing.getAllowedScopeTypes()),
            manifestVersion,
            false,
            now);
      }
    }
    return listCapabilities();
  }

  @Transactional(readOnly = true)
  public List<AuthorizationCapabilitySummary> listCapabilities() {
    return capabilityRepository.findByDeletedAtIsNullOrderByServiceCodeAscCodeAsc().stream()
        .map(AuthorizationCapabilitySummary::from)
        .toList();
  }

  @Transactional
  public AuthorizationRoleBundleSummary createRoleBundle(CreateRoleBundleCommand command) {
    String code = normalizeCode(command.code());
    if (roleBundleRepository.findByCode(code).isPresent()) {
      throw new IllegalStateException("A role bundle with this code already exists.");
    }
    AuthorizationRoleBundle bundle =
        roleBundleRepository.save(
            new AuthorizationRoleBundle(
                code, command.name(), command.description(), command.systemManaged()));
    var created =
        createDraftVersion(
            bundle, 1, command.changeSummary(), command.scopeSlots(), command.grants());
    // The Keycloak client role exists from creation; it gains permissions only once published.
    enqueueRoleDefinitionProjection(bundle, clock.instant());
    return AuthorizationRoleBundleSummary.from(bundle, List.of(roleVersionSummary(created)));
  }

  @Transactional
  public AuthorizationRoleVersionSummary createRoleVersion(
      UUID roleBundleId, CreateRoleVersionCommand command) {
    AuthorizationRoleBundle bundle = requireLockedBundle(roleBundleId);
    int nextVersion =
        roleVersionRepository
            .findFirstByRoleBundleIdAndDeletedAtIsNullOrderByVersionNumberDesc(roleBundleId)
            .map(version -> version.getVersionNumber() + 1)
            .orElse(1);
    AuthorizationRoleVersion version =
        createDraftVersion(
            bundle, nextVersion, command.changeSummary(), command.scopeSlots(), command.grants());
    return roleVersionSummary(version);
  }

  @Transactional(readOnly = true)
  public AuthorizationRoleBundleSummary getRoleBundle(UUID roleBundleId) {
    var bundle = requireBundle(roleBundleId);
    // Older assignment forms use the published definition on this detail endpoint.
    var published = bundle.getCurrentPublishedVersionId();
    return AuthorizationRoleBundleSummary.from(
        bundle,
        published == null ? List.of() : List.of(roleVersionSummary(requireVersion(published))));
  }

  @Transactional
  public AuthorizationApprovalSummary submitRoleVersion(UUID roleVersionId, UUID makerId) {
    AuthorizationRoleVersion version = requireVersion(roleVersionId);
    List<AuthorizationRoleScopeSlot> slots =
        scopeSlotRepository.findByRoleVersionIdAndDeletedAtIsNullOrderBySlotKeyAsc(roleVersionId);
    List<AuthorizationRoleVersionGrant> grants =
        grantRepository.findByRoleVersionIdAndDeletedAtIsNull(roleVersionId);
    if (slots.isEmpty() || grants.isEmpty()) {
      throw new IllegalStateException(
          "A role version requires scopes and capabilities before submission.");
    }
    Instant now = clock.instant();
    version.submit(makerId, now);
    Map<String, Object> snapshot = new LinkedHashMap<>();
    snapshot.put("roleCode", version.getRoleBundle().getCode());
    snapshot.put("versionNumber", version.getVersionNumber());
    snapshot.put("roleName", version.getRoleBundle().getName());
    snapshot.put("reason", version.getChangeSummary());
    snapshot.put("scopeSlots", slots.stream().map(AuthorizationRoleScopeSlot::getSlotKey).toList());
    snapshot.put(
        "capabilities",
        grants.stream().map(grant -> grant.getCapability().getCode()).sorted().toList());
    AuthorizationApprovalRequest request =
        approvalRequestRepository.save(
            new AuthorizationApprovalRequest(
                ROLE_VERSION_TARGET, roleVersionId, PUBLISH_ACTION, makerId, now, snapshot));
    return AuthorizationApprovalSummary.from(request);
  }

  @Transactional
  public AuthorizationAssignmentSummary requestAssignment(
      CreateAssignmentCommand command, UUID makerId) {
    AuthorizationRoleBundle bundle = requireBundle(command.roleBundleId());
    if (bundle.getStatus() == AuthorizationRoleStatus.RETIRED)
      throw new IllegalArgumentException("Retired roles cannot be assigned.");
    AuthorizationRoleVersion effectiveVersion = resolveAssignmentVersion(bundle, command);
    List<AuthorizationRoleScopeSlot> slots =
        scopeSlotRepository.findByRoleVersionIdAndDeletedAtIsNullOrderBySlotKeyAsc(
            effectiveVersion.getId());
    List<AuthorizationRoleVersion.ScopeSlotDefinition> slotDefinitions =
        slots.stream()
            .map(
                slot ->
                    new AuthorizationRoleVersion.ScopeSlotDefinition(
                        slot.getSlotKey(),
                        slot.getScopeType(),
                        slot.isRequired(),
                        slot.getDescription()))
            .toList();
    AuthorizationAssignment assignment =
        assignmentRepository.save(
            new AuthorizationAssignment(
                command.principalType(),
                command.principalReference(),
                bundle,
                command.versionPolicy() == AuthorizationVersionPolicy.PINNED
                    ? effectiveVersion
                    : null,
                command.versionPolicy(),
                command.scopeBindings(),
                slotDefinitions,
                command.startsAt() == null ? clock.instant() : command.startsAt(),
                command.endsAt(),
                makerId));
    Map<String, Object> snapshot = new LinkedHashMap<>();
    snapshot.put("principalType", assignment.getPrincipalType().name());
    snapshot.put("principalReference", assignment.getPrincipalReference());
    snapshot.put("roleCode", bundle.getCode());
    snapshot.put("versionPolicy", assignment.getVersionPolicy().name());
    snapshot.put("scopeBindings", assignment.getScopeBindings());
    approvalRequestRepository.save(
        new AuthorizationApprovalRequest(
            ASSIGNMENT_TARGET,
            assignment.getId(),
            ASSIGN_ACTION,
            makerId,
            clock.instant(),
            snapshot));
    return AuthorizationAssignmentSummary.from(assignment);
  }

  /** A pending request reserves the account but must never grant permissions. */
  @Transactional(readOnly = true)
  public boolean hasDirectRoleOrRequest(UUID userId) {
    return assignmentRepository
        .existsByPrincipalTypeAndPrincipalReferenceAndStatusInAndDeletedAtIsNull(
            AuthorizationPrincipalType.USER,
            userId.toString(),
            List.of(
                AuthorizationAssignmentStatus.ACTIVE,
                AuthorizationAssignmentStatus.PENDING_APPROVAL));
  }

  @Transactional(readOnly = true)
  public boolean hasDirectAccess(UUID userId, Instant asOf) {
    return !assignmentRepository.findEffectiveGrants(userId.toString(), Set.of(), asOf).isEmpty();
  }

  /** Resolve the same published definition as Roles and access, inside the identity transaction. */
  @Transactional
  public AuthorizationAssignmentSummary assignDuringProvisioning(
      UUID userId,
      UUID roleBundleId,
      UUID academicUnitId,
      Map<String, String> supplied,
      Instant startsAt,
      UUID administratorId) {
    var bundle = requireBundle(roleBundleId);
    var versionId = bundle.getCurrentPublishedVersionId();
    if (versionId == null
        || grantRepository.findByRoleVersionIdAndDeletedAtIsNull(versionId).stream()
            .noneMatch(grant -> grant.getCapability().isAssignable())) {
      throw new IllegalArgumentException("Choose a published role with assignable permissions.");
    }
    var slots =
        scopeSlotRepository.findByRoleVersionIdAndDeletedAtIsNullOrderBySlotKeyAsc(versionId);
    Map<String, String> scopeBindings = new LinkedHashMap<>();
    for (var slot : slots) {
      var key = slot.getSlotKey();
      String value =
          switch (slot.getScopeType()) {
            case INSTITUTION -> "INSTITUTION";
            case SELF -> "SELF";
            case ACADEMIC_UNIT ->
                supplied == null ? Objects.toString(academicUnitId, null) : supplied.get(key);
          };
      if (value != null) scopeBindings.put(key, value);
    }
    if (supplied != null && !scopeBindings.entrySet().containsAll(supplied.entrySet())) {
      throw new IllegalArgumentException("The role scopes have changed. Select the role again.");
    }
    for (var existing :
        assignmentRepository
            .findByPrincipalTypeAndPrincipalReferenceAndDeletedAtIsNullOrderByStartsAtDesc(
                AuthorizationPrincipalType.USER, userId.toString())) {
      if (existing.getRoleBundle().getId().equals(roleBundleId)
          && existing.getScopeBindings().equals(scopeBindings)
          && existing.getStatus() != AuthorizationAssignmentStatus.REJECTED
          && existing.getStatus() != AuthorizationAssignmentStatus.REVOKED) {
        return AuthorizationAssignmentSummary.from(existing);
      }
    }
    AuthorizationAssignmentSummary requested =
        requestAssignment(
            new CreateAssignmentCommand(
                AuthorizationPrincipalType.USER,
                userId.toString(),
                roleBundleId,
                null,
                AuthorizationVersionPolicy.FLOATING,
                scopeBindings,
                startsAt,
                null),
            administratorId);
    if (!automaticProvisioningApproval
        || !MakerCheckerEntity.canOverrideMakerChecker(administratorId)) {
      return requested;
    }
    approvalRequestRepository
        .findByStatusAndDeletedAtIsNullOrderByRequestedAtAsc(
            AuthorizationApprovalRequest.Status.PENDING)
        .stream()
        .filter(request -> request.getTargetId().equals(requested.id()))
        .findFirst()
        .ifPresent(
            request ->
                decideApproval(
                    request.getId(),
                    administratorId,
                    true,
                    "Approved while provisioning the user."));
    return AuthorizationAssignmentSummary.from(requireAssignment(requested.id()));
  }

  @Transactional
  public void requestUserChanges(UUID userId, UserAssignmentChanges changes, UUID maker) {
    var direct =
        assignmentRepository
            .findByPrincipalTypeAndPrincipalReferenceAndDeletedAtIsNullOrderByStartsAtDesc(
                AuthorizationPrincipalType.USER, userId.toString());
    Set<UUID> changed = new LinkedHashSet<>();
    for (var id : changes.removals()) {
      var assignment = editable(direct, id, changed, true);
      var originals = directAssignments.versions(userId, id, false);
      submitRevocation(assignment, maker, originals);
    }
    for (var id : changes.originalRemovals()) {
      var versions = directAssignments.versions(userId, id, true);
      if (versions.isEmpty()
          || approvalRequestRepository.existsByTargetIdAndStatus(
              id, AuthorizationApprovalRequest.Status.PENDING)) {
        throw new IllegalArgumentException(
            "Choose a current direct assignment without pending changes.");
      }
      var original = directAssignments.requireOriginal(id, userId);
      var snapshot = new LinkedHashMap<String, Object>();
      snapshot.put("principalType", "USER");
      snapshot.put("principalReference", userId.toString());
      snapshot.put("roleCode", original.getRole().getCode());
      snapshot.put("roleName", original.getRole().getName());
      snapshot.put(
          "scope",
          Objects.toString(
              original.getAcademicUnitId(),
              "APPLICANT".equals(original.getRole().getCode())
                  ? "Own records"
                  : "Institution-wide"));
      snapshot.put("originalVersions", versions);
      approvalRequestRepository.save(
          new AuthorizationApprovalRequest(
              REVOCATION_TARGET,
              id,
              DirectAssignments.ORIGINAL_REVOCATION,
              maker,
              clock.instant(),
              snapshot));
    }
    for (var selection : changes.selections()) {
      var original =
          selection.assignmentId() == null
              ? null
              : editable(direct, selection.assignmentId(), changed, false);
      var bundle = requireBundle(selection.roleBundleId());
      if (original != null && !original.getRoleBundle().getId().equals(bundle.getId())) {
        throw new IllegalArgumentException(
            "Remove the old role before changing the responsibility.");
      }
      validateSelection(
          bundle, original, selection.scopeBindings(), selection.endsAt(), userId.toString());
      if (original == null) {
        requestAssignment(
            new CreateAssignmentCommand(
                AuthorizationPrincipalType.USER,
                userId.toString(),
                bundle.getId(),
                null,
                AuthorizationVersionPolicy.FLOATING,
                selection.scopeBindings(),
                null,
                selection.endsAt()),
            maker);
      } else {
        var snapshot = new LinkedHashMap<String, Object>();
        snapshot.put("principalReference", userId.toString());
        snapshot.put("roleCode", bundle.getCode());
        snapshot.put("previousScope", original.getScopeBindings());
        snapshot.put("scopeBindings", selection.scopeBindings());
        snapshot.put("previousEnd", Objects.toString(original.getEndsAt(), ""));
        snapshot.put("endsAt", Objects.toString(selection.endsAt(), ""));
        approvalRequestRepository.save(
            new AuthorizationApprovalRequest(
                ASSIGNMENT_TARGET,
                original.getId(),
                EDIT_ACTION,
                maker,
                clock.instant(),
                snapshot));
      }
    }
  }

  private AuthorizationAssignment editable(
      List<AuthorizationAssignment> direct, UUID id, Set<UUID> changed, boolean removal) {
    var assignment =
        direct.stream()
            .filter(row -> row.getId().equals(id))
            .findFirst()
            .orElseThrow(
                () -> new IllegalArgumentException("Choose a direct assignment for this user."));
    var now = clock.instant();
    // Scheduled grants can be cancelled before the start of their validity window.
    var effectiveAt =
        removal && assignment.getStartsAt().isAfter(now) ? assignment.getStartsAt() : now;
    if (!changed.add(id)
        || !assignment.isActiveAt(effectiveAt)
        || approvalRequestRepository.existsByTargetIdAndStatus(
            id, AuthorizationApprovalRequest.Status.PENDING)) {
      throw new IllegalArgumentException("Choose an assignment without pending changes.");
    }
    return assignment;
  }

  private void validateSelection(
      AuthorizationRoleBundle bundle,
      AuthorizationAssignment original,
      Map<String, String> bindings,
      Instant expiry,
      String principal) {
    if (expiry != null && !expiry.isAfter(clock.instant())) {
      throw new IllegalArgumentException("The end date must be in the future.");
    }
    var version =
        original != null && original.getRoleVersion() != null
            ? original.getRoleVersion().getId()
            : bundle.getCurrentPublishedVersionId();
    if (version == null
        || grantRepository.findByRoleVersionIdAndDeletedAtIsNull(version).stream()
            .noneMatch(grant -> grant.getCapability().isAssignable())) {
      throw new IllegalArgumentException("Choose a published role with assignable permissions.");
    }
    var keys = new LinkedHashSet<>(bindings.keySet());
    for (var slot :
        scopeSlotRepository.findByRoleVersionIdAndDeletedAtIsNullOrderBySlotKeyAsc(version)) {
      if (keys.remove(slot.getSlotKey())) {
        AuthorizationAssignment.validateBinding(
            slot.getScopeType(), bindings.get(slot.getSlotKey()), principal);
      } else if (slot.isRequired()) {
        throw new IllegalArgumentException("Missing scope: " + slot.getSlotKey());
      }
    }
    if (!keys.isEmpty()) throw new IllegalArgumentException("Unknown role scope.");
    for (var row :
        assignmentRepository
            .findByPrincipalTypeAndPrincipalReferenceAndDeletedAtIsNullOrderByStartsAtDesc(
                AuthorizationPrincipalType.USER, principal)) {
      if (row != original
          && row.getRoleBundle().getId().equals(bundle.getId())
          && row.getScopeBindings().equals(bindings)
          && (row.getStatus() == AuthorizationAssignmentStatus.ACTIVE
              || row.getStatus() == AuthorizationAssignmentStatus.PENDING_APPROVAL)) {
        throw new IllegalArgumentException(
            "This role and scope are already assigned or awaiting approval.");
      }
    }
  }

  @SuppressWarnings("unchecked")
  private void approveEdit(
      AuthorizationAssignment assignment, AuthorizationApprovalRequest request, Instant now) {
    if (!assignment.isActiveAt(now))
      throw new IllegalStateException("This assignment is no longer active.");
    var snapshot = request.getRequestSnapshot();
    var bindings = (Map<String, String>) snapshot.get("scopeBindings");
    String end = snapshot.get("endsAt").toString();
    Instant expiry = end.isEmpty() ? null : Instant.parse(end);
    validateSelection(
        assignment.getRoleBundle(),
        assignment,
        bindings,
        expiry,
        assignment.getPrincipalReference());
    assignment.applyApprovedEdit(bindings, expiry);
    incrementEpoch(assignment.getPrincipalType(), assignment.getPrincipalReference());
    enqueueAssignmentProjection(assignment, "ASSIGN_CLIENT_ROLE", now);
  }

  @Transactional
  public AuthorizationApprovalSummary requestRevocation(UUID assignmentId, UUID makerId) {
    AuthorizationAssignment assignment = requireAssignment(assignmentId);
    if (!assignment.isActiveAt(clock.instant())) {
      throw new IllegalStateException("Only an active assignment can be submitted for revocation.");
    }
    return submitRevocation(assignment, makerId, Map.of());
  }

  private AuthorizationApprovalSummary submitRevocation(
      AuthorizationAssignment assignment, UUID makerId, Map<String, String> originals) {
    var assignmentId = assignment.getId();
    Map<String, Object> snapshot = new LinkedHashMap<>();
    snapshot.put("principalType", assignment.getPrincipalType().name());
    snapshot.put("principalReference", assignment.getPrincipalReference());
    snapshot.put("roleCode", assignment.getRoleBundle().getCode());
    snapshot.put("scopeBindings", assignment.getScopeBindings());
    if (!originals.isEmpty()) {
      snapshot.put("originalVersions", originals);
      snapshot.put("assignmentVersion", Long.toString(assignment.getVersion()));
    }
    return AuthorizationApprovalSummary.from(
        approvalRequestRepository.save(
            new AuthorizationApprovalRequest(
                REVOCATION_TARGET,
                assignmentId,
                REVOKE_ACTION,
                makerId,
                clock.instant(),
                snapshot)));
  }

  @Transactional
  public AuthorizationApprovalSummary decideApproval(
      UUID approvalRequestId, UUID checkerId, boolean approved, String comment) {
    AuthorizationApprovalRequest request =
        approvalRequestRepository
            .findById(approvalRequestId)
            .orElseThrow(() -> new IllegalArgumentException("Approval request not found."));
    Instant now = clock.instant();
    request.decide(checkerId, approved, comment, now);
    switch (request.getTargetType()) {
      case ROLE_VERSION_TARGET -> decideRoleVersion(request, checkerId, approved, now);
      case ASSIGNMENT_TARGET -> decideAssignment(request, checkerId, approved, now);
      case REVOCATION_TARGET -> decideRevocation(request, checkerId, approved, now);
      default -> throw new IllegalStateException("Unsupported authorization approval target.");
    }
    return AuthorizationApprovalSummary.from(request);
  }

  @Transactional(readOnly = true)
  public List<AuthorizationApprovalSummary> listPendingApprovals() {
    return approvalRequestRepository
        .findByStatusAndDeletedAtIsNullOrderByRequestedAtAsc(
            AuthorizationApprovalRequest.Status.PENDING)
        .stream()
        .map(AuthorizationApprovalSummary::from)
        .toList();
  }

  @Transactional(readOnly = true)
  public List<AuthorizationAssignmentSummary> listAssignments(
      AuthorizationPrincipalType principalType, String principalReference) {
    return assignmentRepository
        .findByPrincipalTypeAndPrincipalReferenceAndDeletedAtIsNullOrderByStartsAtDesc(
            principalType, requireText(principalReference, "Principal reference"))
        .stream()
        .map(AuthorizationAssignmentSummary::from)
        .toList();
  }

  @Transactional(readOnly = true)
  public List<AuthorizationSyncSummary> listSyncEvents() {
    return syncEventRepository.findTop200ByDeletedAtIsNullOrderByCreatedAtDesc().stream()
        .map(AuthorizationSyncSummary::from)
        .toList();
  }

  @Transactional
  public AuthorizationSyncSummary retrySync(UUID syncEventId) {
    AuthorizationKeycloakSyncEvent event =
        syncEventRepository
            .findById(syncEventId)
            .orElseThrow(() -> new IllegalArgumentException("Synchronization event not found."));
    event.retryNow(clock.instant());
    return AuthorizationSyncSummary.from(event);
  }

  /**
   * Queues the whole Keycloak projection again: permission roles, every role's client role, the
   * permission composites of published roles and the client-role mappings of active assignments.
   * Projection actions are idempotent, so this repairs drift or roles missing from Keycloak.
   */
  @Transactional
  public AuthorizationKeycloakResynchronizationSummary resynchronizeKeycloakProjection() {
    Instant now = clock.instant();
    int permissionCount = 0;
    for (AuthorizationCapability capability :
        capabilityRepository.findByDeletedAtIsNullOrderByServiceCodeAscCodeAsc()) {
      if (capability.isAssignable()) {
        requeueSyncEvent(permissionProjectionEvent(capability, now), now);
        permissionCount++;
      }
    }
    int roleCount = 0;
    int publishedRoleCount = 0;
    int assignmentCount = 0;
    for (AuthorizationRoleBundle bundle :
        roleBundleRepository.findByDeletedAtIsNullOrderByNameAsc()) {
      requeueSyncEvent(roleDefinitionProjectionEvent(bundle, now), now);
      roleCount++;
      UUID publishedVersionId = bundle.getCurrentPublishedVersionId();
      if (publishedVersionId == null) {
        continue;
      }
      AuthorizationRoleVersion publishedVersion = requireVersion(publishedVersionId);
      String checksum = definitionChecksum(publishedVersionId);
      requeueSyncEvent(
          rolePermissionsProjectionEvent(bundle, publishedVersion, checksum, now), now);
      publishedRoleCount++;
      for (AuthorizationAssignment assignment :
          assignmentRepository.findByRoleBundleIdAndDeletedAtIsNull(bundle.getId())) {
        if (assignment.getStatus().name().equals("ACTIVE")) {
          requeueSyncEvent(assignmentProjectionEvent(assignment, "ASSIGN_CLIENT_ROLE", now), now);
          assignmentCount++;
        }
      }
    }
    return new AuthorizationKeycloakResynchronizationSummary(
        permissionCount, roleCount, publishedRoleCount, assignmentCount);
  }

  @Transactional(readOnly = true)
  public List<EffectiveCapabilityGrant> hypotheticalGrants(
      UUID roleBundleId, UUID roleVersionId, Map<String, String> scopeBindings) {
    AuthorizationRoleBundle bundle = requireBundle(roleBundleId);
    UUID effectiveVersionId =
        roleVersionId == null ? bundle.getCurrentPublishedVersionId() : roleVersionId;
    if (effectiveVersionId == null) {
      throw new IllegalStateException("The role bundle has no version to simulate.");
    }
    AuthorizationRoleVersion version = requireVersion(effectiveVersionId);
    if (!version.getRoleBundle().getId().equals(bundle.getId())) {
      throw new IllegalArgumentException(
          "The simulated role version does not belong to the bundle.");
    }
    Map<String, String> bindings = scopeBindings == null ? Map.of() : Map.copyOf(scopeBindings);
    Map<UUID, AuthorizationRoleScopeSlot> slots = new LinkedHashMap<>();
    scopeSlotRepository
        .findByRoleVersionIdAndDeletedAtIsNullOrderBySlotKeyAsc(effectiveVersionId)
        .forEach(slot -> slots.put(slot.getId(), slot));
    for (AuthorizationRoleScopeSlot slot : slots.values()) {
      if (slot.isRequired()
          && slot.getScopeType() != AuthorizationScopeType.INSTITUTION
          && !bindings.containsKey(slot.getSlotKey())) {
        throw new IllegalArgumentException(
            "Scope binding " + slot.getSlotKey() + " is required for this role.");
      }
    }
    return grantRepository.findByRoleVersionIdAndDeletedAtIsNull(effectiveVersionId).stream()
        .map(
            grant -> {
              AuthorizationRoleScopeSlot slot = slots.get(grant.getScopeSlot().getId());
              return new EffectiveCapabilityGrant(
                  null,
                  bundle.getCode(),
                  grant.getCapability().getCode(),
                  slot.getScopeType(),
                  scopeReference(slot, bindings));
            })
        .toList();
  }

  private AuthorizationRoleVersion createDraftVersion(
      AuthorizationRoleBundle bundle,
      int versionNumber,
      String changeSummary,
      List<ScopeSlotCommand> scopeSlotCommands,
      List<CapabilityGrantCommand> grantCommands) {
    List<ScopeSlotCommand> safeScopeSlotCommands =
        scopeSlotCommands == null ? List.of() : scopeSlotCommands;
    List<CapabilityGrantCommand> safeGrantCommands =
        grantCommands == null ? List.of() : grantCommands;
    List<AuthorizationRoleVersion.ScopeSlotDefinition> definitions =
        safeScopeSlotCommands.stream()
            .map(
                slot ->
                    new AuthorizationRoleVersion.ScopeSlotDefinition(
                        slot.slotKey(), slot.scopeType(), slot.required(), slot.description()))
            .toList();
    List<AuthorizationRoleVersion.CapabilityGrantDefinition> grantDefinitions =
        safeGrantCommands.stream()
            .map(
                grant ->
                    new AuthorizationRoleVersion.CapabilityGrantDefinition(
                        normalizeCode(grant.capabilityCode()), grant.scopeSlotKey()))
            .toList();
    AuthorizationRoleVersion version =
        new AuthorizationRoleVersion(bundle, versionNumber, changeSummary);
    version.replaceDefinition(definitions, grantDefinitions);
    roleVersionRepository.save(version);

    Map<String, AuthorizationRoleScopeSlot> slotsByKey = new LinkedHashMap<>();
    for (ScopeSlotCommand slotCommand : safeScopeSlotCommands) {
      AuthorizationRoleScopeSlot slot =
          scopeSlotRepository.save(
              new AuthorizationRoleScopeSlot(
                  version,
                  slotCommand.slotKey(),
                  slotCommand.scopeType(),
                  slotCommand.required(),
                  slotCommand.description()));
      slotsByKey.put(slot.getSlotKey(), slot);
    }
    for (CapabilityGrantCommand grantCommand : safeGrantCommands) {
      AuthorizationCapability capability =
          capabilityRepository
              .findByCode(normalizeCode(grantCommand.capabilityCode()))
              .orElseThrow(
                  () ->
                      new IllegalArgumentException(
                          "Capability " + grantCommand.capabilityCode() + " is not registered."));
      AuthorizationRoleScopeSlot slot = slotsByKey.get(grantCommand.scopeSlotKey());
      if (slot == null) {
        throw new IllegalArgumentException(
            "Capability "
                + capability.getCode()
                + " references unknown scope slot "
                + grantCommand.scopeSlotKey()
                + ".");
      }
      if (!capability.isAssignable()) {
        throw new IllegalArgumentException(
            "Capability " + capability.getCode() + " is retired and cannot be assigned.");
      }
      if (!capability.allows(slot.getScopeType())) {
        throw new IllegalArgumentException(
            "Capability "
                + capability.getCode()
                + " does not allow "
                + slot.getScopeType()
                + " scope.");
      }
      grantRepository.save(new AuthorizationRoleVersionGrant(version, capability, slot));
    }
    return version;
  }

  private UUID scopeReference(AuthorizationRoleScopeSlot slot, Map<String, String> scopeBindings) {
    if (slot.getScopeType() == AuthorizationScopeType.INSTITUTION) {
      return null;
    }
    String reference = scopeBindings.get(slot.getSlotKey());
    if (reference == null || reference.isBlank() || "SELF".equalsIgnoreCase(reference)) {
      return null;
    }
    try {
      return UUID.fromString(reference);
    } catch (IllegalArgumentException exception) {
      throw new IllegalArgumentException(
          "Scope binding " + slot.getSlotKey() + " must be a valid identifier.", exception);
    }
  }

  private void decideRoleVersion(
      AuthorizationApprovalRequest request, UUID checkerId, boolean approved, Instant now) {
    AuthorizationRoleVersion version = requireVersion(request.getTargetId());
    if (!approved) {
      version.reject(checkerId, now);
      return;
    }
    version.approve(checkerId, now);
    AuthorizationRoleBundle bundle = requireLockedBundle(version.getRoleBundle().getId());
    UUID previousVersionId = bundle.getCurrentPublishedVersionId();
    if (previousVersionId != null && !previousVersionId.equals(version.getId())) {
      AuthorizationRoleVersion previousVersion = requireVersion(previousVersionId);
      if (previousVersion.getStatus() == AuthorizationRoleVersionStatus.PUBLISHED) {
        previousVersion.supersede();
      }
    }
    String checksum = definitionChecksum(version.getId());
    version.publish(now, checksum);
    bundle.publish(version.getId());
    enqueueRoleProjection(bundle, version, checksum, now);
    enqueueRolePermissionsProjection(bundle, version, checksum, now);
    assignmentRepository.findByRoleBundleIdAndDeletedAtIsNull(bundle.getId()).stream()
        .filter(assignment -> assignment.getStatus().name().equals("ACTIVE"))
        .forEach(
            assignment -> {
              incrementEpoch(assignment.getPrincipalType(), assignment.getPrincipalReference());
              enqueueAssignmentProjection(assignment, "ASSIGN_CLIENT_ROLE", now);
            });
  }

  private void decideAssignment(
      AuthorizationApprovalRequest request, UUID checkerId, boolean approved, Instant now) {
    AuthorizationAssignment assignment = requireAssignment(request.getTargetId());
    if (EDIT_ACTION.equals(request.getActionCode())) {
      if (approved) approveEdit(assignment, request, now);
      return;
    }
    if (approved) {
      assignment.approve(checkerId, now);
      incrementEpoch(assignment.getPrincipalType(), assignment.getPrincipalReference());
      enqueueAssignmentProjection(assignment, "ASSIGN_CLIENT_ROLE", now);
    } else {
      assignment.reject(checkerId, now);
    }
  }

  private void decideRevocation(
      AuthorizationApprovalRequest request, UUID checkerId, boolean approved, Instant now) {
    if (!approved) return;
    var snapshot = request.getRequestSnapshot();
    boolean originalOnly = DirectAssignments.ORIGINAL_REVOCATION.equals(request.getActionCode());
    if (originalOnly || snapshot.containsKey("originalVersions")) {
      var versions = (Map<?, ?>) snapshot.get("originalVersions");
      var userId = UUID.fromString(snapshot.get("principalReference").toString());
      if (!versions.equals(directAssignments.versions(userId, request.getTargetId(), originalOnly)))
        throw new IllegalStateException("The assignment changed. Review it again.");
      directAssignments.expire(userId, versions, checkerId, now);
      if (originalOnly) {
        incrementEpoch(AuthorizationPrincipalType.USER, userId.toString());
        return;
      }
    }
    AuthorizationAssignment assignment = requireAssignment(request.getTargetId());
    if (snapshot.containsKey("assignmentVersion")
        && !Long.toString(assignment.getVersion()).equals(snapshot.get("assignmentVersion")))
      throw new IllegalStateException("The assignment changed. Review it again.");
    assignment.revoke(checkerId, now);
    incrementEpoch(assignment.getPrincipalType(), assignment.getPrincipalReference());
    enqueueAssignmentProjection(assignment, "REMOVE_CLIENT_ROLE", now);
  }

  private AuthorizationRoleVersion resolveAssignmentVersion(
      AuthorizationRoleBundle bundle, CreateAssignmentCommand command) {
    UUID versionId =
        command.versionPolicy() == AuthorizationVersionPolicy.PINNED
            ? command.roleVersionId()
            : bundle.getCurrentPublishedVersionId();
    if (versionId == null) {
      throw new IllegalStateException("The role bundle has no published version.");
    }
    AuthorizationRoleVersion version = requireVersion(versionId);
    if (!version.getRoleBundle().getId().equals(bundle.getId()) || !version.isPublished()) {
      throw new IllegalArgumentException(
          "Assignment role version is not a published bundle version.");
    }
    return version;
  }

  private void incrementEpoch(AuthorizationPrincipalType principalType, String principalReference) {
    AuthorizationPermissionEpoch epoch =
        permissionEpochRepository
            .findByPrincipalTypeAndPrincipalReference(principalType.name(), principalReference)
            .orElseGet(
                () -> new AuthorizationPermissionEpoch(principalType.name(), principalReference));
    if (epoch.getId() != null) {
      epoch.increment();
    }
    permissionEpochRepository.save(epoch);
  }

  /** ADR-0023: each assignable permission is mirrored as a Keycloak client role. */
  private void enqueuePermissionProjection(AuthorizationCapability capability, Instant now) {
    saveSyncEvent(permissionProjectionEvent(capability, now));
  }

  private AuthorizationKeycloakSyncEvent permissionProjectionEvent(
      AuthorizationCapability capability, Instant now) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("permissionCode", capability.getCode());
    payload.put("name", capability.getName());
    payload.put("description", capability.getDescription());
    return new AuthorizationKeycloakSyncEvent(
        "PERMISSION",
        capability.getId(),
        "UPSERT_PERMISSION_ROLE",
        payload,
        sha256(
            capability.getCode() + "|" + capability.getName() + "|" + capability.getDescription()),
        now);
  }

  /** ADR-0023: a published role becomes a Keycloak composite of exactly its permissions. */
  private void enqueueRolePermissionsProjection(
      AuthorizationRoleBundle bundle,
      AuthorizationRoleVersion version,
      String checksum,
      Instant now) {
    saveSyncEvent(rolePermissionsProjectionEvent(bundle, version, checksum, now));
  }

  private AuthorizationKeycloakSyncEvent rolePermissionsProjectionEvent(
      AuthorizationRoleBundle bundle,
      AuthorizationRoleVersion version,
      String checksum,
      Instant now) {
    List<String> permissionCodes =
        grantRepository.findByRoleVersionIdAndDeletedAtIsNull(version.getId()).stream()
            .map(grant -> grant.getCapability().getCode())
            .distinct()
            .sorted()
            .toList();
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("roleCode", bundle.getCode());
    payload.put("permissionCodes", permissionCodes);
    return new AuthorizationKeycloakSyncEvent(
        "ROLE_BUNDLE", bundle.getId(), "SET_ROLE_PERMISSIONS", payload, checksum, now);
  }

  private void enqueueRoleProjection(
      AuthorizationRoleBundle bundle,
      AuthorizationRoleVersion version,
      String checksum,
      Instant now) {
    Map<String, Object> payload = roleProjectionPayload(bundle);
    payload.put("versionNumber", version.getVersionNumber());
    saveSyncEvent(
        new AuthorizationKeycloakSyncEvent(
            "ROLE_BUNDLE", bundle.getId(), "UPSERT_CLIENT_ROLE", payload, checksum, now));
  }

  /** A newly created role is mirrored as a Keycloak client role before it is published. */
  private void enqueueRoleDefinitionProjection(AuthorizationRoleBundle bundle, Instant now) {
    saveSyncEvent(roleDefinitionProjectionEvent(bundle, now));
  }

  private AuthorizationKeycloakSyncEvent roleDefinitionProjectionEvent(
      AuthorizationRoleBundle bundle, Instant now) {
    Map<String, Object> payload = roleProjectionPayload(bundle);
    String checksum =
        sha256(
            "ROLE_DEFINITION|"
                + payload.get("roleCode")
                + "|"
                + payload.get("roleName")
                + "|"
                + payload.get("description"));
    return new AuthorizationKeycloakSyncEvent(
        "ROLE_BUNDLE", bundle.getId(), "UPSERT_CLIENT_ROLE", payload, checksum, now);
  }

  private Map<String, Object> roleProjectionPayload(AuthorizationRoleBundle bundle) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("roleCode", bundle.getCode());
    payload.put("roleName", bundle.getName());
    payload.put(
        "description",
        bundle.getDescription() == null ? bundle.getName() : bundle.getDescription());
    return payload;
  }

  private void enqueueAssignmentProjection(
      AuthorizationAssignment assignment, String actionCode, Instant now) {
    saveSyncEvent(assignmentProjectionEvent(assignment, actionCode, now));
  }

  private AuthorizationKeycloakSyncEvent assignmentProjectionEvent(
      AuthorizationAssignment assignment, String actionCode, Instant now) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("principalType", assignment.getPrincipalType().name());
    payload.put("principalReference", assignment.getPrincipalReference());
    payload.put("roleCode", assignment.getRoleBundle().getCode());
    String checksum =
        sha256(assignment.getId() + ":" + actionCode + ":" + assignment.getStatus().name());
    return new AuthorizationKeycloakSyncEvent(
        "ASSIGNMENT", assignment.getId(), actionCode, payload, checksum, now);
  }

  private void saveSyncEvent(AuthorizationKeycloakSyncEvent event) {
    findExistingSyncEvent(event).orElseGet(() -> syncEventRepository.save(event));
  }

  /** Saves the event, or sends an identical earlier event to Keycloak again. */
  private void requeueSyncEvent(AuthorizationKeycloakSyncEvent event, Instant now) {
    findExistingSyncEvent(event)
        .ifPresentOrElse(
            existing -> existing.requestResynchronization(now),
            () -> syncEventRepository.save(event));
  }

  private java.util.Optional<AuthorizationKeycloakSyncEvent> findExistingSyncEvent(
      AuthorizationKeycloakSyncEvent event) {
    return syncEventRepository.findByAggregateTypeAndAggregateIdAndActionCodeAndExpectedChecksum(
        event.getAggregateType(),
        event.getAggregateId(),
        event.getActionCode(),
        event.getExpectedChecksum());
  }

  private String definitionChecksum(UUID roleVersionId) {
    List<String> values = new ArrayList<>();
    scopeSlotRepository
        .findByRoleVersionIdAndDeletedAtIsNullOrderBySlotKeyAsc(roleVersionId)
        .forEach(
            slot ->
                values.add(
                    "S:"
                        + slot.getSlotKey()
                        + ":"
                        + slot.getScopeType()
                        + ":"
                        + slot.isRequired()));
    grantRepository.findByRoleVersionIdAndDeletedAtIsNull(roleVersionId).stream()
        .map(
            grant ->
                "G:" + grant.getCapability().getCode() + ":" + grant.getScopeSlot().getSlotKey())
        .sorted()
        .forEach(values::add);
    return sha256(String.join("|", values));
  }

  private String sha256(String value) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 is unavailable.", exception);
    }
  }

  private AuthorizationRoleVersionSummary roleVersionSummary(AuthorizationRoleVersion version) {
    List<AuthorizationScopeSlotSummary> slots =
        scopeSlotRepository
            .findByRoleVersionIdAndDeletedAtIsNullOrderBySlotKeyAsc(version.getId())
            .stream()
            .map(AuthorizationScopeSlotSummary::from)
            .toList();
    List<AuthorizationCapabilityGrantSummary> grants =
        grantRepository.findByRoleVersionIdAndDeletedAtIsNull(version.getId()).stream()
            .sorted(Comparator.comparing(grant -> grant.getCapability().getCode()))
            .map(AuthorizationCapabilityGrantSummary::from)
            .toList();
    return AuthorizationRoleVersionSummary.from(version, slots, grants);
  }

  private AuthorizationRoleBundle requireBundle(UUID roleBundleId) {
    return roleBundleRepository
        .findById(roleBundleId)
        .orElseThrow(() -> new IllegalArgumentException("Role bundle not found."));
  }

  private AuthorizationRoleBundle requireLockedBundle(UUID roleBundleId) {
    return roleBundleRepository
        .lockById(roleBundleId)
        .orElseThrow(() -> new IllegalArgumentException("Role bundle not found."));
  }

  private AuthorizationRoleVersion requireVersion(UUID roleVersionId) {
    return roleVersionRepository
        .findById(roleVersionId)
        .orElseThrow(() -> new IllegalArgumentException("Role version not found."));
  }

  private AuthorizationAssignment requireAssignment(UUID assignmentId) {
    return assignmentRepository
        .findByIdAndDeletedAtIsNull(assignmentId)
        .orElseThrow(() -> new IllegalArgumentException("Role assignment not found."));
  }

  private static Set<AuthorizationScopeType> scopeTypes(Set<String> values) {
    Set<AuthorizationScopeType> result = new LinkedHashSet<>();
    values.forEach(value -> result.add(AuthorizationScopeType.valueOf(value)));
    return result;
  }

  private static String normalizeCode(String value) {
    return requireText(value, "Code").toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(label + " is required.");
    }
    return value.trim();
  }
}
