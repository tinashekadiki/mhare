package zw.ac.uz.emhare.coreidentity.authorization.application.command;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPermissionGroup;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRiskLevel;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationVersionPolicy;

/** Application commands for governed authorization lifecycle operations. @author Tinashe K */
public final class AuthorizationGovernanceCommands {

  private AuthorizationGovernanceCommands() {}

  public record CapabilityManifestCommand(
      String serviceCode, String manifestVersion, List<CapabilityDefinition> capabilities) {}

  public record CapabilityDefinition(
      String code,
      String name,
      String description,
      AuthorizationRiskLevel riskLevel,
      Set<AuthorizationScopeType> allowedScopeTypes,
      List<AuthorizationPermissionGroup> groups) {

    public CapabilityDefinition {
      groups = groups == null ? List.of() : List.copyOf(groups);
    }

    public CapabilityDefinition(
        String code,
        String name,
        String description,
        AuthorizationRiskLevel riskLevel,
        Set<AuthorizationScopeType> allowedScopeTypes) {
      this(code, name, description, riskLevel, allowedScopeTypes, List.of());
    }
  }

  public record ScopeSlotCommand(
      String slotKey, AuthorizationScopeType scopeType, boolean required, String description) {}

  public record CapabilityGrantCommand(String capabilityCode, String scopeSlotKey) {}

  public record CreateRoleBundleCommand(
      String code,
      String name,
      String description,
      boolean systemManaged,
      String changeSummary,
      List<ScopeSlotCommand> scopeSlots,
      List<CapabilityGrantCommand> grants) {}

  public record CreateRoleVersionCommand(
      String changeSummary,
      List<ScopeSlotCommand> scopeSlots,
      List<CapabilityGrantCommand> grants) {}

  public record CreateAssignmentCommand(
      AuthorizationPrincipalType principalType,
      String principalReference,
      UUID roleBundleId,
      UUID roleVersionId,
      AuthorizationVersionPolicy versionPolicy,
      Map<String, String> scopeBindings,
      Instant startsAt,
      Instant endsAt) {}
}
