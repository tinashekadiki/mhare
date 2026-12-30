package zw.ac.uz.emhare.coreidentity.rbac.application.command;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;
import zw.ac.uz.emhare.coreidentity.rbac.*;

/**
 * @author Tinashe K
 */
public record ProvisionedRoleAssignmentCommand(
    @NotNull UUID roleId,
    UUID academicUnitId,
    Instant startsAt,
    java.util.Map<String, String> scopeBindings) {}
