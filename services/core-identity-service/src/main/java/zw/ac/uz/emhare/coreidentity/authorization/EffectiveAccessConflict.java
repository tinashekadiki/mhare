package zw.ac.uz.emhare.coreidentity.authorization;

/** Explainable segregation-of-duties signal in effective-access results. @author Tinashe K */
public record EffectiveAccessConflict(
    String severity, String capabilityACode, String capabilityBCode, String message) {}
