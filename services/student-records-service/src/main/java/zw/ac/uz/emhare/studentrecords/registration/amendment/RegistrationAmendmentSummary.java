package zw.ac.uz.emhare.studentrecords.registration.amendment;

import java.time.Instant;
import java.util.UUID;
import zw.ac.uz.emhare.studentrecords.registration.amendment.domain.model.RegistrationAmendment;

/**
 * @author Tinashe K
 */
public record RegistrationAmendmentSummary(
    UUID id,
    UUID registrationSessionId,
    String registrationNumber,
    int amendmentNumber,
    RegistrationAmendment.Status status,
    String reason,
    String beforeModulesJson,
    String proposedModulesJson,
    String eligibilityEvidenceJson,
    Instant eligibilityCheckedAt,
    UUID registrationWindowId,
    UUID registrationOverrideId,
    boolean approvalRequired,
    UUID requestedByUserId,
    Instant requestedAt,
    UUID decidedByUserId,
    Instant decidedAt,
    String decisionReason,
    UUID appliedByUserId,
    Instant appliedAt,
    long version) {}
