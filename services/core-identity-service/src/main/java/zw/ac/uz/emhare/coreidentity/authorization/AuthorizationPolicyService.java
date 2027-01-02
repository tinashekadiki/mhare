package zw.ac.uz.emhare.coreidentity.authorization;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationAssignmentStatus;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationAssignmentRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationConflictRuleRepository;
import zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence.AuthorizationPermissionEpochRepository;

/** Authoritative, fail-closed application authorization evaluator. @author Tinashe K */
@Service
public class AuthorizationPolicyService {

  private final AuthorizationAssignmentRepository assignmentRepository;
  private final AuthorizationConflictRuleRepository conflictRuleRepository;
  private final AuthorizationPermissionEpochRepository permissionEpochRepository;
  private final Clock clock;

  public AuthorizationPolicyService(
      AuthorizationAssignmentRepository assignmentRepository,
      AuthorizationConflictRuleRepository conflictRuleRepository,
      AuthorizationPermissionEpochRepository permissionEpochRepository,
      Clock clock) {
    this.assignmentRepository = assignmentRepository;
    this.conflictRuleRepository = conflictRuleRepository;
    this.permissionEpochRepository = permissionEpochRepository;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public boolean hasPendingAssignment(UUID userId) {
    return assignmentRepository
        .existsByPrincipalTypeAndPrincipalReferenceAndStatusInAndDeletedAtIsNull(
            AuthorizationPrincipalType.USER,
            userId.toString(),
            List.of(AuthorizationAssignmentStatus.PENDING_APPROVAL));
  }

  @Transactional(readOnly = true)
  public EffectiveAccessSummary effectiveAccess(UUID userId, Set<String> keycloakGroups) {
    if (userId == null) {
      return new EffectiveAccessSummary(null, List.of(), List.of(), 0);
    }
    Set<String> normalizedGroups =
        keycloakGroups == null ? Set.of() : new LinkedHashSet<>(keycloakGroups);
    List<EffectiveCapabilityGrant> grants = new ArrayList<>();
    for (EffectiveGrantProjection projection :
        assignmentRepository.findEffectiveGrants(
            userId.toString(), normalizedGroups, clock.instant())) {
      EffectiveCapabilityGrant grant = toGrant(projection);
      if (grant != null) {
        grants.add(grant);
      }
    }
    Set<String> capabilityCodes = new LinkedHashSet<>();
    grants.forEach(grant -> capabilityCodes.add(grant.capabilityCode()));
    long permissionEpoch =
        permissionEpochRepository.findEpoch("USER", userId.toString())
            + normalizedGroups.stream()
                .mapToLong(group -> permissionEpochRepository.findEpoch("GROUP", group))
                .sum();
    return new EffectiveAccessSummary(
        userId,
        grants,
        conflictRuleRepository.findConflicts(Set.copyOf(capabilityCodes)),
        permissionEpoch);
  }

  @Transactional(readOnly = true)
  public boolean allows(
      UUID userId,
      Set<String> keycloakGroups,
      String capabilityCode,
      AuthorizationScopeType scopeType,
      UUID scopeId) {
    return effectiveAccess(userId, keycloakGroups).allows(capabilityCode, scopeType, scopeId);
  }

  @Transactional(readOnly = true)
  public EffectiveAccessSummary simulateAccess(
      UUID userId, Set<String> keycloakGroups, List<EffectiveCapabilityGrant> hypotheticalGrants) {
    EffectiveAccessSummary currentAccess = effectiveAccess(userId, keycloakGroups);
    List<EffectiveCapabilityGrant> combinedGrants = new ArrayList<>(currentAccess.grants());
    if (hypotheticalGrants != null) {
      combinedGrants.addAll(hypotheticalGrants);
    }
    Set<String> capabilityCodes = new LinkedHashSet<>();
    combinedGrants.forEach(grant -> capabilityCodes.add(grant.capabilityCode()));
    return new EffectiveAccessSummary(
        userId,
        combinedGrants,
        conflictRuleRepository.findConflicts(Set.copyOf(capabilityCodes)),
        currentAccess.permissionEpoch());
  }

  private EffectiveCapabilityGrant toGrant(EffectiveGrantProjection projection) {
    try {
      AuthorizationScopeType scopeType = AuthorizationScopeType.valueOf(projection.scopeType());
      UUID scopeId =
          scopeType == AuthorizationScopeType.ACADEMIC_UNIT
              ? UUID.fromString(projection.scopeReference())
              : parseOptionalUuid(projection.scopeReference());
      return new EffectiveCapabilityGrant(
          projection.assignmentId(),
          projection.roleCode(),
          projection.capabilityCode(),
          scopeType,
          scopeId);
    } catch (IllegalArgumentException | NullPointerException exception) {
      // Invalid persisted scope data never broadens access.
      return null;
    }
  }

  private UUID parseOptionalUuid(String value) {
    if (value == null || value.isBlank() || "SELF".equals(value)) {
      return null;
    }
    return UUID.fromString(value);
  }
}
