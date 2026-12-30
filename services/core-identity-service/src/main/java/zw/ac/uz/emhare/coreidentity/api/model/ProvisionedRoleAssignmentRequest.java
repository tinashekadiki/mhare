package zw.ac.uz.emhare.coreidentity.api.model;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;
import zw.ac.uz.emhare.coreidentity.*;

/**
 * @author Tinashe K
 */
public record ProvisionedRoleAssignmentRequest(
    @NotNull UUID roleId,
    UUID academicUnitId,
    Instant startsAt,
    java.util.Map<String, String> scopeBindings) {}
