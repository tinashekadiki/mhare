package zw.ac.uz.emhare.coreidentity.authorization;

import java.util.UUID;

/** Flattened database projection used by the fail-closed policy evaluator. @author Tinashe K */
public record EffectiveGrantProjection(
    UUID assignmentId,
    String roleCode,
    String capabilityCode,
    String scopeType,
    String scopeReference) {}
