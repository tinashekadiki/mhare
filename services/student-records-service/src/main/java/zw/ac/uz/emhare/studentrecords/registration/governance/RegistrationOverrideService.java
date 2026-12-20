package zw.ac.uz.emhare.studentrecords.registration.governance;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProgrammeEnrolmentRepository;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationGovernanceRequests.RequestOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationOverrideSummary;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverrideStatus;
import zw.ac.uz.emhare.studentrecords.registration.governance.infrastructure.persistence.RegistrationOverrideRepository;

/**
 * Governs registration override maker-checker decisions and concurrency-safe consumption. @author
 * Tinashe K
 */
@Service
public class RegistrationOverrideService {
  public static final String REGISTRATION_WINDOW_RULE = "REGISTRATION_WINDOW";

  private final RegistrationOverrideRepository repository;
  private final StudentProfileRepository studentRepository;
  private final StudentProgrammeEnrolmentRepository enrolmentRepository;
  private final Clock clock;
  private final RegisterReader registers;

  public RegistrationOverrideService(
      RegisterReader registers,
      RegistrationOverrideRepository repository,
      StudentProfileRepository studentRepository,
      StudentProgrammeEnrolmentRepository enrolmentRepository,
      Clock clock) {
    this.repository = repository;
    this.studentRepository = studentRepository;
    this.enrolmentRepository = enrolmentRepository;
    this.clock = clock;
    this.registers = registers;
  }

  @Transactional
  public RegistrationOverrideSummary request(RequestOverride command, UUID actorUserId) {
    StudentProfile student =
        studentRepository
            .findByIdAndDeletedAtIsNull(command.studentId())
            .orElseThrow(() -> new IllegalArgumentException("Student was not found."));
    StudentProgrammeEnrolment enrolment =
        enrolmentRepository
            .findByIdAndDeletedAtIsNull(command.programmeEnrolmentId())
            .orElseThrow(() -> new IllegalArgumentException("Programme enrolment was not found."));
    RegistrationOverride override =
        repository.saveAndFlush(
            new RegistrationOverride(
                student,
                enrolment,
                command.academicPeriodId(),
                command.ruleCode(),
                command.moduleId(),
                command.scopeType(),
                command.scopeId(),
                command.validFrom(),
                command.validUntil(),
                command.maximumUses(),
                command.reason(),
                command.evidenceJson(),
                actorUserId,
                clock.instant()));
    return summary(override);
  }

  @Transactional
  public RegistrationOverrideSummary approve(
      UUID overrideId, long expectedVersion, String reason, UUID actorUserId) {
    RegistrationOverride override = requireOverride(overrideId);
    requireVersion(override, expectedVersion);
    override.approve(actorUserId, reason, clock.instant());
    return summary(repository.saveAndFlush(override));
  }

  @Transactional
  public RegistrationOverrideSummary reject(
      UUID overrideId, long expectedVersion, String reason, UUID actorUserId) {
    RegistrationOverride override = requireOverride(overrideId);
    requireVersion(override, expectedVersion);
    override.reject(actorUserId, reason, clock.instant());
    return summary(repository.saveAndFlush(override));
  }

  @Transactional(readOnly = true)
  public Optional<RegistrationOverride> findUsable(
      UUID studentId,
      UUID programmeEnrolmentId,
      UUID academicPeriodId,
      String ruleCode,
      UUID moduleId) {
    Instant now = clock.instant();
    return repository
        .findAllByStudentIdAndProgrammeEnrolmentIdAndAcademicPeriodIdAndRuleCodeIgnoreCaseAndStatusAndDeletedAtIsNullOrderByRequestedAtDesc(
            studentId,
            programmeEnrolmentId,
            academicPeriodId,
            ruleCode,
            RegistrationOverrideStatus.APPROVED)
        .stream()
        .filter(override -> override.isUsableFor(ruleCode, moduleId, now))
        .findFirst();
  }

  @Transactional
  public RegistrationOverride consume(
      UUID overrideId, String ruleCode, UUID moduleId, UUID actorUserId) {
    RegistrationOverride override =
        repository
            .findByIdForUpdate(overrideId)
            .orElseThrow(
                () -> new IllegalArgumentException("Registration override was not found."));
    override.consume(ruleCode, moduleId, actorUserId, clock.instant());
    return repository.saveAndFlush(override);
  }

  @Transactional(readOnly = true)
  public Page<RegistrationOverrideSummary> list(Pageable pageable, Map<String, String> parameters) {
    return registers
        .read(
            RegistrationOverride.class,
            "from RegistrationOverride r join r.student s join r.programmeEnrolment e where"
                + " r.deletedAt is null",
            Map.of(),
            Map.of(
                "studentName",
                List.of("concat(s.firstName,' ',s.lastName)", "s.studentNumber", "e.programmeCode"),
                "ruleCode",
                List.of("r.ruleCode", "r.requestReason"),
                "validFrom",
                List.of("r.validFrom", "r.validUntil"),
                "consumedUses",
                List.of("r.consumedUses", "r.maximumUses"),
                "status",
                List.of("r.status")),
            "r.requestedAt desc",
            parameters,
            pageable)
        .map(this::summary);
  }

  private RegistrationOverride requireOverride(UUID id) {
    return repository
        .findByIdAndDeletedAtIsNull(id)
        .orElseThrow(() -> new IllegalArgumentException("Registration override was not found."));
  }

  private void requireVersion(RegistrationOverride override, long expectedVersion) {
    if (override.getVersion() != expectedVersion) {
      throw new IllegalStateException(
          "Registration override was changed by another user. Refresh before retrying.");
    }
  }

  private RegistrationOverrideSummary summary(RegistrationOverride override) {
    StudentProfile student = override.getStudent();
    StudentProgrammeEnrolment enrolment = override.getProgrammeEnrolment();
    return new RegistrationOverrideSummary(
        override.getId(),
        student.getId(),
        student.getStudentNumber(),
        student.getFirstName() + " " + student.getLastName(),
        enrolment.getId(),
        enrolment.getProgrammeCode(),
        override.getAcademicPeriodId(),
        override.getRuleCode(),
        override.getModuleId(),
        override.getScopeType(),
        override.getScopeId(),
        override.getValidFrom(),
        override.getValidUntil(),
        override.getMaximumUses(),
        override.getConsumedUses(),
        override.getStatus(),
        override.getRequestReason(),
        override.getEvidenceJson(),
        override.getRequestedByUserId(),
        override.getRequestedAt(),
        override.getDecidedByUserId(),
        override.getDecidedAt(),
        override.getDecisionReason(),
        override.getLastConsumedAt(),
        override.getLastConsumedByUserId(),
        override.getVersion());
  }
}
