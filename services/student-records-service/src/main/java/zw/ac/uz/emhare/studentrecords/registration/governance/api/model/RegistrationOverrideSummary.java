package zw.ac.uz.emhare.studentrecords.registration.governance.api.model;

import java.time.Instant;
import java.util.UUID;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverrideScopeType;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverrideStatus;

/**
 * @author Tinashe K
 */
public record RegistrationOverrideSummary(
    UUID id,
    UUID studentId,
    String studentNumber,
    String studentName,
    UUID programmeEnrolmentId,
    String programmeCode,
    UUID academicPeriodId,
    String ruleCode,
    UUID moduleId,
    RegistrationOverrideScopeType scopeType,
    UUID scopeId,
    Instant validFrom,
    Instant validUntil,
    int maximumUses,
    int consumedUses,
    RegistrationOverrideStatus status,
    String requestReason,
    String evidenceJson,
    UUID requestedByUserId,
    Instant requestedAt,
    UUID decidedByUserId,
    Instant decidedAt,
    String decisionReason,
    Instant lastConsumedAt,
    UUID lastConsumedByUserId,
    long version) {}
