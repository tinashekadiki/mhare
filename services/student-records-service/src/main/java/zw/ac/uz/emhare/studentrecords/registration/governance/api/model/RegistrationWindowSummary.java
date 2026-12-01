package zw.ac.uz.emhare.studentrecords.registration.governance.api.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentType;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowStatus;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowType;

/**
 * @author Tinashe K
 */
public record RegistrationWindowSummary(
    UUID id,
    String code,
    String name,
    UUID academicPeriodId,
    RegistrationWindowType windowType,
    Instant opensAt,
    Instant closesAt,
    RegistrationWindowStatus status,
    UUID programmeLevelId,
    UUID academicUnitId,
    UUID programmeId,
    StudentType studentType,
    Integer studyStage,
    Integer minimumModuleCount,
    Integer maximumModuleCount,
    BigDecimal minimumCredits,
    BigDecimal maximumCredits,
    String ruleConfigurationJson,
    UUID requestedByUserId,
    Instant requestedAt,
    UUID approvedByUserId,
    Instant approvedAt,
    String approvalReason,
    UUID retiredByUserId,
    Instant retiredAt,
    String retirementReason,
    long version) {}
