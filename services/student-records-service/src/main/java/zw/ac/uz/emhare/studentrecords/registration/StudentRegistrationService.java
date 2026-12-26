package zw.ac.uz.emhare.studentrecords.registration;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProgrammeEnrolmentRepository;
import zw.ac.uz.emhare.studentrecords.integration.StudentRecordsIntegrationOutboxService;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationCatalogue;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationModuleOption;
import zw.ac.uz.emhare.studentrecords.registration.RegistrationSummary.RegisteredModuleSummary;
import zw.ac.uz.emhare.studentrecords.registration.api.model.RegistrationRequests.CreateOwnRegistration;
import zw.ac.uz.emhare.studentrecords.registration.api.model.RegistrationRequests.CreateRegistration;
import zw.ac.uz.emhare.studentrecords.registration.attempt.ModuleAttemptRequirementService;
import zw.ac.uz.emhare.studentrecords.registration.capacity.ModuleCapacityService;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.ModuleSelectionSource;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationModule;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationStatus;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationStatusEvent;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationType;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.RegistrationEligibilityService;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.RegistrationEligibilityService.EligibilityValidation;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationOverrideService;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationWindowPolicyService;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationWindowPolicyService.ResolvedRegistrationWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowContext;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationModuleRepository;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationSessionRepository;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationStatusEventRepository;

/**
 * @author Tinashe K
 */
@Service
public class StudentRegistrationService {

  private final StudentProfileRepository studentRepository;
  private final StudentProgrammeEnrolmentRepository programmeEnrolmentRepository;
  private final RegistrationSessionRepository registrationSessionRepository;
  private final RegistrationModuleRepository registrationModuleRepository;
  private final RegistrationStatusEventRepository statusEventRepository;
  private final AcademicRegistrationCatalogueClient academicCatalogueClient;
  private final StudentRecordsIntegrationOutboxService outboxService;
  private final RegistrationWindowPolicyService windowPolicyService;
  private final RegistrationOverrideService overrideService;
  private final Clock clock;
  private ModuleCapacityService moduleCapacityService;
  private ModuleAttemptRequirementService moduleAttemptRequirementService;
  private RegistrationEligibilityService registrationEligibilityService;

  public StudentRegistrationService(
      StudentProfileRepository studentRepository,
      StudentProgrammeEnrolmentRepository programmeEnrolmentRepository,
      RegistrationSessionRepository registrationSessionRepository,
      RegistrationModuleRepository registrationModuleRepository,
      RegistrationStatusEventRepository statusEventRepository,
      AcademicRegistrationCatalogueClient academicCatalogueClient,
      StudentRecordsIntegrationOutboxService outboxService,
      RegistrationWindowPolicyService windowPolicyService,
      RegistrationOverrideService overrideService,
      Clock clock) {
    this.studentRepository = studentRepository;
    this.programmeEnrolmentRepository = programmeEnrolmentRepository;
    this.registrationSessionRepository = registrationSessionRepository;
    this.registrationModuleRepository = registrationModuleRepository;
    this.statusEventRepository = statusEventRepository;
    this.academicCatalogueClient = academicCatalogueClient;
    this.outboxService = outboxService;
    this.windowPolicyService = windowPolicyService;
    this.overrideService = overrideService;
    this.clock = clock;
  }

  @Autowired(required = false)
  void setModuleCapacityService(ModuleCapacityService moduleCapacityService) {
    this.moduleCapacityService = moduleCapacityService;
  }

  @Autowired(required = false)
  void setModuleAttemptRequirementService(ModuleAttemptRequirementService service) {
    this.moduleAttemptRequirementService = service;
  }

  @Autowired(required = false)
  void setRegistrationEligibilityService(RegistrationEligibilityService service) {
    this.registrationEligibilityService = service;
  }

  @Transactional
  public RegistrationSummary create(CreateRegistration command, UUID actorUserId) {
    StudentProfile student =
        studentRepository
            .findByIdAndDeletedAtIsNull(command.studentId())
            .orElseThrow(() -> new IllegalArgumentException("Student was not found."));
    return createRegistration(
        student,
        command.programmeEnrolmentId(),
        command.academicPeriodId(),
        command.programmePeriodNumber(),
        command.registrationType(),
        command.selectedElectiveCurriculumModuleIds(),
        ModuleSelectionSource.STAFF_ELECTIVE,
        actorUserId);
  }

  @Transactional
  public RegistrationSummary createForUser(CreateOwnRegistration command, UUID actorUserId) {
    StudentProfile student = requireStudentForUser(actorUserId);
    return createRegistration(
        student,
        command.programmeEnrolmentId(),
        command.academicPeriodId(),
        command.programmePeriodNumber(),
        RegistrationType.NORMAL,
        command.selectedElectiveCurriculumModuleIds(),
        ModuleSelectionSource.STUDENT_ELECTIVE,
        actorUserId);
  }

  private RegistrationSummary createRegistration(
      StudentProfile student,
      UUID programmeEnrolmentId,
      UUID academicPeriodId,
      int programmePeriodNumber,
      RegistrationType registrationType,
      Set<UUID> selectedElectiveCurriculumModuleIds,
      ModuleSelectionSource electiveSelectionSource,
      UUID actorUserId) {
    if (!student.isActive()) {
      throw new IllegalStateException("Only an active student can start registration.");
    }
    StudentProgrammeEnrolment programmeEnrolment =
        programmeEnrolmentRepository
            .findByIdAndDeletedAtIsNull(programmeEnrolmentId)
            .orElseThrow(
                () -> new IllegalArgumentException("Student programme enrolment was not found."));
    if (!programmeEnrolment.getStudent().getId().equals(student.getId())) {
      throw new IllegalArgumentException(
          "Programme enrolment does not belong to the selected student.");
    }
    if (!programmeEnrolment.isActive()) {
      throw new IllegalStateException("Only an active programme enrolment can be registered.");
    }
    if (registrationSessionRepository
        .existsByStudentIdAndAcademicPeriodIdAndStatusNotAndDeletedAtIsNull(
            student.getId(), academicPeriodId, RegistrationStatus.CANCELLED)) {
      throw new IllegalStateException(
          "The student already has a registration for this academic period.");
    }

    RegistrationCatalogue catalogue =
        registrationCatalogue(programmeEnrolment, academicPeriodId, programmePeriodNumber);
    RegistrationWindowContext windowContext = windowContext(student, programmeEnrolment, catalogue);
    OptionalPolicy initialPolicy =
        resolveRegistrationPolicy(
            student,
            programmeEnrolment,
            academicPeriodId,
            windowContext,
            registrationType,
            false,
            actorUserId);
    RegistrationType effectiveRegistrationType =
        initialPolicy.window() != null && initialPolicy.window().late()
            ? RegistrationType.LATE
            : registrationType;
    Map<UUID, ModuleSelectionSource> requiredAttemptSources =
        moduleAttemptRequirementService == null
            ? Map.of()
            : moduleAttemptRequirementService.requiredSources(
                student.getId(), programmeEnrolment.getId(), academicPeriodId);
    Set<UUID> availableCurriculumIds =
        catalogue.modules().stream()
            .map(RegistrationModuleOption::curriculumModuleId)
            .collect(java.util.stream.Collectors.toSet());
    if (!availableCurriculumIds.containsAll(requiredAttemptSources.keySet())) {
      throw new IllegalStateException(
          "A required carry or repeat Module is not available in the approved registration catalogue.");
    }
    List<RegistrationModuleOption> selectedModules =
        new java.util.ArrayList<>(
            selectModules(catalogue.modules(), selectedElectiveCurriculumModuleIds));
    Set<UUID> selectedCurriculumIds =
        selectedModules.stream()
            .map(RegistrationModuleOption::curriculumModuleId)
            .collect(java.util.stream.Collectors.toSet());
    catalogue.modules().stream()
        .filter(option -> requiredAttemptSources.containsKey(option.curriculumModuleId()))
        .filter(option -> selectedCurriculumIds.add(option.curriculumModuleId()))
        .forEach(selectedModules::add);
    if (selectedModules.isEmpty()) {
      throw new IllegalStateException(
          "Registration must contain at least one approved curriculum Module.");
    }

    if (programmeEnrolment.getProgrammeVersionId() == null) {
      programmeEnrolment.assignRegistrationCurriculum(catalogue.programmeVersionId());
      // The database checks the enrolment version before inserting the registration session.
      programmeEnrolmentRepository.saveAndFlush(programmeEnrolment);
    }
    String registrationNumber = student.getStudentNumber();
    Instant now = clock.instant();
    RegistrationSession registration =
        new RegistrationSession(
            registrationNumber,
            student,
            programmeEnrolment,
            catalogue,
            effectiveRegistrationType,
            now);
    registration.recordRegistrationPolicy(
        initialPolicy.window() == null ? null : initialPolicy.window().window(),
        initialPolicy.override(),
        effectiveRegistrationType == RegistrationType.LATE,
        null);
    registrationSessionRepository.saveAndFlush(registration);
    List<RegistrationModule> modules =
        selectedModules.stream()
            .map(
                option ->
                    new RegistrationModule(
                        registration,
                        option,
                        requiredAttemptSources.containsKey(option.curriculumModuleId())
                            ? requiredAttemptSources.get(option.curriculumModuleId())
                            : "COMPULSORY".equals(option.moduleType())
                                ? ModuleSelectionSource.AUTO_COMPULSORY
                                : electiveSelectionSource))
            .toList();
    registrationModuleRepository.saveAll(modules);
    statusEventRepository.save(
        new RegistrationStatusEvent(
            registration,
            null,
            RegistrationStatus.DRAFT,
            "Registration initiated from the approved curriculum.",
            actorUserId,
            now));
    if (registrationEligibilityService != null
        && registrationEligibilityService.requiresFinancialClearance(
            initialPolicy.window() == null ? null : initialPolicy.window().window())) {
      registration.requestFinancialClearance(now);
      outboxService.enqueueFinancialClearanceRequested(registration);
    }
    return summary(registration, modules);
  }

  @Transactional
  public RegistrationSummary refreshFinancialClearanceForUser(
      UUID registrationId, UUID actorUserId) {
    return refreshFinancialClearance(requireOwnedRegistration(registrationId, actorUserId));
  }

  @Transactional
  public RegistrationSummary refreshFinancialClearance(UUID registrationId) {
    return refreshFinancialClearance(requireRegistration(registrationId));
  }

  private RegistrationSummary refreshFinancialClearance(RegistrationSession registration) {
    if (registration.getFinancialClearanceRequestSequence() == 0) {
      throw new IllegalStateException(
          "Financial clearance is not required by this registration's active policy.");
    }
    registration.requestFinancialClearance(clock.instant());
    outboxService.enqueueFinancialClearanceRequested(registration);
    return summary(registration, modules(registration.getId()));
  }

  @Transactional
  public RegistrationSummary completeForUser(
      UUID registrationId, long expectedVersion, UUID actorUserId) {
    RegistrationSession registration = requireOwnedRegistration(registrationId, actorUserId);
    return completeRegistration(
        registration,
        expectedVersion,
        "Student accepted the registration declaration; completion validated automatically.",
        actorUserId);
  }

  @Transactional
  public RegistrationSummary complete(
      UUID registrationId, long expectedVersion, String reason, UUID actorUserId) {
    return completeRegistration(
        requireRegistration(registrationId), expectedVersion, reason, actorUserId);
  }

  private RegistrationSummary completeRegistration(
      RegistrationSession registration, long expectedVersion, String reason, UUID actorUserId) {
    List<RegistrationModule> modules = modules(registration.getId());
    if (registration.getStatus() == RegistrationStatus.CONFIRMED
        && registration.isAutomaticallyConfirmed()) {
      return summary(registration, modules);
    }
    registration.requireCompletable(expectedVersion);
    if (modules.isEmpty()) {
      throw new IllegalStateException("A registration without Modules cannot be completed.");
    }
    RegistrationCatalogue catalogue = validateCompletion(registration, modules);
    Instant now = clock.instant();
    StudentProfile policyStudent = registration.getStudent();
    StudentProgrammeEnrolment policyEnrolment = registration.getProgrammeEnrolment();
    RegistrationWindowContext policyContext =
        new RegistrationWindowContext(
            registration.getAcademicPeriodId(),
            registration.getProgrammeLevelId(),
            registration.getOwningAcademicUnitId(),
            policyEnrolment.getProgrammeId(),
            policyStudent.getStudentType(),
            registration.getProgrammePeriodNumber());
    OptionalPolicy completionPolicy =
        resolveRegistrationPolicy(
            policyStudent,
            policyEnrolment,
            registration.getAcademicPeriodId(),
            policyContext,
            registration.getRegistrationType(),
            true,
            actorUserId);
    EligibilityValidation eligibility =
        registrationEligibilityService == null
            ? null
            : registrationEligibilityService.validate(
                registration,
                modules,
                catalogue,
                completionPolicy.window() == null ? null : completionPolicy.window().window(),
                actorUserId);
    if (moduleCapacityService != null) {
      Map<UUID, RegistrationModuleOption> catalogueModules =
          catalogue.modules().stream()
              .collect(
                  java.util.stream.Collectors.toMap(
                      RegistrationModuleOption::curriculumModuleId, option -> option));
      for (RegistrationModule module : modules) {
        RegistrationModuleOption option = catalogueModules.get(module.getCurriculumModuleId());
        if (option != null && option.capacityLimit() != null) {
          moduleCapacityService.project(
              registration.getAcademicPeriodId(),
              option.curriculumModuleId(),
              option.moduleId(),
              option.capacityLimit(),
              "ACADEMIC_SETUP",
              option.offeringPolicyVersion() == null ? 0 : option.offeringPolicyVersion());
        }
      }
      moduleCapacityService.reserve(registration, modules, actorUserId);
    }
    registration.recordRegistrationPolicy(
        completionPolicy.window() == null ? null : completionPolicy.window().window(),
        completionPolicy.override(),
        registration.getRegistrationType() == RegistrationType.LATE,
        now);
    if (eligibility != null) {
      registration.recordEligibilityEvidence(eligibility.evidenceJson(), eligibility.checkedAt());
    }
    RegistrationStatus previous = registration.complete(actorUserId, reason, now, expectedVersion);
    if (moduleAttemptRequirementService != null) {
      moduleAttemptRequirementService.fulfill(registration, modules);
    }
    if (moduleCapacityService != null) {
      moduleCapacityService.confirm(registration);
    }
    recordStatus(registration, previous, reason, actorUserId, now);
    outboxService.enqueueRegistrationConfirmed(registration, modules);
    outboxService.enqueueRegistrationBillingFacts(registration, modules);
    outboxService.enqueueRegistrationActionNotification(
        registration,
        "Registration for "
            + registration.getAcademicPeriodName()
            + " is complete and was confirmed automatically. No staff approval is required.");
    return summary(registration, modules);
  }

  private RegistrationCatalogue validateCompletion(
      RegistrationSession registration, List<RegistrationModule> modules) {
    StudentProfile student =
        studentRepository
            .findByIdAndDeletedAtIsNull(registration.getStudent().getId())
            .orElseThrow(
                () -> new IllegalStateException("The registered student is no longer available."));
    StudentProgrammeEnrolment enrolment =
        programmeEnrolmentRepository
            .findByIdAndDeletedAtIsNull(registration.getProgrammeEnrolment().getId())
            .orElseThrow(
                () -> new IllegalStateException("The programme enrolment is no longer available."));
    if (!student.isActive()
        || !enrolment.isActive()
        || !enrolment.getStudent().getId().equals(student.getId())
        || !registration.getProgrammeVersionId().equals(enrolment.getProgrammeVersionId())) {
      throw new IllegalStateException(
          "Registration requires the same active student and programme enrolment.");
    }
    RegistrationCatalogue catalogue =
        academicCatalogueClient.getRegistrationCatalogue(
            registration.getAcademicPeriodId(),
            registration.getProgrammeVersionId(),
            registration.getProgrammePeriodNumber());
    validateCatalogue(enrolment, catalogue);
    if (!registration.getAcademicPeriodId().equals(catalogue.academicPeriodId())
        || registration.getProgrammePeriodNumber() != catalogue.periodNumber()
        || !registration.getOwningAcademicUnitId().equals(catalogue.owningAcademicUnitId())
        || !registration.getProgrammeLevelId().equals(catalogue.programmeLevelId())) {
      throw new IllegalStateException(
          "The registration catalogue has changed. Contact Registry to review the draft.");
    }
    Map<UUID, RegistrationModuleOption> availableModules =
        catalogue.modules().stream()
            .collect(
                java.util.stream.Collectors.toMap(
                    RegistrationModuleOption::curriculumModuleId, option -> option));
    Set<UUID> selectedIds = new HashSet<>();
    for (RegistrationModule module : modules) {
      RegistrationModuleOption option = availableModules.get(module.getCurriculumModuleId());
      if (option == null
          || !selectedIds.add(module.getCurriculumModuleId())
          || !module.getModuleId().equals(option.moduleId())
          || !module.getCurriculumModuleType().equals(option.moduleType())
          || module.getCreditValue().compareTo(option.creditValue()) != 0
          || !sameMark(module.getMinimumMarkRequired(), option.minimumMarkRequired())) {
        throw new IllegalStateException(
            "Registered Modules no longer match the approved curriculum. Contact Registry.");
      }
    }
    if (catalogue.modules().stream()
        .anyMatch(
            option ->
                "COMPULSORY".equals(option.moduleType())
                    && !selectedIds.contains(option.curriculumModuleId()))) {
      throw new IllegalStateException(
          "All compulsory Modules must be included before completing registration.");
    }
    return catalogue;
  }

  private boolean sameMark(BigDecimal registered, BigDecimal current) {
    return registered == null || current == null
        ? Objects.equals(registered, current)
        : registered.compareTo(current) == 0;
  }

  private RegistrationWindowContext windowContext(
      StudentProfile student,
      StudentProgrammeEnrolment enrolment,
      RegistrationCatalogue catalogue) {
    return new RegistrationWindowContext(
        catalogue.academicPeriodId(),
        catalogue.programmeLevelId(),
        catalogue.owningAcademicUnitId(),
        enrolment.getProgrammeId(),
        student.getStudentType(),
        catalogue.periodNumber());
  }

  private OptionalPolicy resolveRegistrationPolicy(
      StudentProfile student,
      StudentProgrammeEnrolment enrolment,
      UUID academicPeriodId,
      RegistrationWindowContext context,
      RegistrationType registrationType,
      boolean consumeOverride,
      UUID actorUserId) {
    ResolvedRegistrationWindow window =
        (consumeOverride
                ? windowPolicyService.resolveExact(context, registrationType)
                : windowPolicyService.resolve(context, registrationType))
            .orElse(null);
    if (window != null) {
      return new OptionalPolicy(window, null);
    }
    RegistrationOverride override =
        overrideService
            .findUsable(
                student.getId(),
                enrolment.getId(),
                academicPeriodId,
                RegistrationOverrideService.REGISTRATION_WINDOW_RULE,
                null)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "No applicable registration window is open. Registry must configure a window or approve a time-bound override."));
    if (consumeOverride) {
      override =
          overrideService.consume(
              override.getId(),
              RegistrationOverrideService.REGISTRATION_WINDOW_RULE,
              null,
              actorUserId);
    }
    return new OptionalPolicy(null, override);
  }

  private record OptionalPolicy(ResolvedRegistrationWindow window, RegistrationOverride override) {}

  @Transactional
  public RegistrationSummary reject(
      UUID registrationId, long expectedVersion, String reason, UUID actorUserId) {
    RegistrationSession registration = requireRegistration(registrationId);
    Instant now = clock.instant();
    RegistrationStatus previous = registration.reject(actorUserId, reason, now, expectedVersion);
    recordStatus(registration, previous, reason, actorUserId, now);
    outboxService.enqueueRegistrationActionNotification(
        registration,
        "Registration for "
            + registration.getAcademicPeriodName()
            + " was rejected. Review the reason and contact Registry if clarification is required: "
            + reason.trim());
    return summary(registration, modules(registrationId));
  }

  @Transactional(readOnly = true)
  public UUID studentIdForUser(UUID actorUserId) {
    return requireStudentForUser(actorUserId).getId();
  }

  @Transactional(readOnly = true)
  public RegistrationAccessSummary registrationAccessForUser(
      UUID programmeEnrolmentId,
      UUID academicPeriodId,
      int programmePeriodNumber,
      UUID actorUserId) {
    StudentProfile student = requireStudentForUser(actorUserId);
    StudentProgrammeEnrolment enrolment =
        programmeEnrolmentRepository
            .findByIdAndDeletedAtIsNull(programmeEnrolmentId)
            .orElseThrow(
                () -> new IllegalArgumentException("Student programme enrolment was not found."));
    if (!enrolment.getStudent().getId().equals(student.getId())) {
      throw new IllegalArgumentException(
          "Programme enrolment does not belong to the authenticated student.");
    }
    RegistrationCatalogue catalogue =
        registrationCatalogue(enrolment, academicPeriodId, programmePeriodNumber);
    try {
      ResolvedRegistrationWindow window =
          windowPolicyService
              .resolve(windowContext(student, enrolment, catalogue), RegistrationType.NORMAL)
              .orElse(null);
      if (window != null) {
        return new RegistrationAccessSummary(
            true,
            window.late() ? RegistrationType.LATE : RegistrationType.NORMAL,
            window.window().getId(),
            window.window().getCode(),
            window.window().getClosesAt(),
            null,
            window.late()
                ? "The normal window is closed. This registration will be classified as late."
                : "The applicable registration window is open.");
      }
      RegistrationOverride override =
          overrideService
              .findUsable(
                  student.getId(),
                  enrolment.getId(),
                  academicPeriodId,
                  RegistrationOverrideService.REGISTRATION_WINDOW_RULE,
                  null)
              .orElse(null);
      if (override != null) {
        return new RegistrationAccessSummary(
            true,
            RegistrationType.NORMAL,
            null,
            null,
            override.getValidUntil(),
            override.getId(),
            "An approved, time-bound registration deadline override applies.");
      }
      return new RegistrationAccessSummary(
          false,
          RegistrationType.NORMAL,
          null,
          null,
          null,
          null,
          "No applicable normal or late registration window is open. Contact Registry if exceptional access is required.");
    } catch (IllegalStateException exception) {
      return new RegistrationAccessSummary(
          false, RegistrationType.NORMAL, null, null, null, null, exception.getMessage());
    }
  }

  private List<RegistrationModuleOption> selectModules(
      List<RegistrationModuleOption> availableModules, Set<UUID> selectedElectiveIds) {
    Set<UUID> selected = new HashSet<>(selectedElectiveIds);
    Set<UUID> availableElectives =
        availableModules.stream()
            .filter(module -> !"COMPULSORY".equals(module.moduleType()))
            .map(RegistrationModuleOption::curriculumModuleId)
            .collect(java.util.stream.Collectors.toSet());
    if (!availableElectives.containsAll(selected)) {
      throw new IllegalArgumentException(
          "One or more selected electives are not in the approved curriculum period.");
    }
    return availableModules.stream()
        .filter(
            module ->
                "COMPULSORY".equals(module.moduleType())
                    || selected.contains(module.curriculumModuleId()))
        .toList();
  }

  private RegistrationCatalogue registrationCatalogue(
      StudentProgrammeEnrolment enrolment, UUID academicPeriodId, int programmePeriodNumber) {
    RegistrationCatalogue catalogue =
        enrolment.getProgrammeVersionId() == null
            ? academicCatalogueClient.getRegistrationCatalogueForProgramme(
                academicPeriodId, enrolment.getProgrammeId(), programmePeriodNumber)
            : academicCatalogueClient.getRegistrationCatalogue(
                academicPeriodId, enrolment.getProgrammeVersionId(), programmePeriodNumber);
    validateCatalogue(enrolment, catalogue);
    return catalogue;
  }

  private void validateCatalogue(
      StudentProgrammeEnrolment enrolment, RegistrationCatalogue catalogue) {
    if (catalogue.programmeVersionId() == null
        || (enrolment.getProgrammeVersionId() != null
            && !enrolment.getProgrammeVersionId().equals(catalogue.programmeVersionId()))
        || !enrolment.getProgrammeId().equals(catalogue.programmeId())) {
      throw new IllegalStateException(
          "Academic catalogue does not match the student's programme enrolment.");
    }
  }

  private void recordStatus(
      RegistrationSession registration,
      RegistrationStatus previous,
      String reason,
      UUID actorUserId,
      Instant now) {
    registrationSessionRepository.saveAndFlush(registration);
    statusEventRepository.save(
        new RegistrationStatusEvent(
            registration, previous, registration.getStatus(), reason, actorUserId, now));
  }

  private RegistrationSession requireRegistration(UUID registrationId) {
    return registrationSessionRepository
        .findByIdAndDeletedAtIsNull(registrationId)
        .orElseThrow(() -> new IllegalArgumentException("Registration was not found."));
  }

  private StudentProfile requireStudentForUser(UUID actorUserId) {
    return studentRepository
        .findByUserIdAndDeletedAtIsNull(actorUserId)
        .orElseThrow(
            () ->
                new IllegalArgumentException(
                    "No active student identity is linked to the authenticated user."));
  }

  private RegistrationSession requireOwnedRegistration(UUID registrationId, UUID actorUserId) {
    RegistrationSession registration = requireRegistration(registrationId);
    StudentProfile student = requireStudentForUser(actorUserId);
    if (!registration.getStudent().getId().equals(student.getId())) {
      throw new IllegalArgumentException(
          "Registration does not belong to the authenticated student.");
    }
    return registration;
  }

  private List<RegistrationModule> modules(UUID registrationId) {
    return registrationModuleRepository.findAllByRegistrationSessionIdOrderBySortOrderAsc(
        registrationId);
  }

  static RegistrationSummary summary(
      RegistrationSession registration, List<RegistrationModule> modules) {
    BigDecimal totalCredits =
        modules.stream()
            .map(RegistrationModule::getCreditValue)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    StudentProfile student = registration.getStudent();
    StudentProgrammeEnrolment enrolment = registration.getProgrammeEnrolment();
    return new RegistrationSummary(
        registration.getId(),
        registration.getRegistrationNumber(),
        student.getId(),
        student.getStudentNumber(),
        student.getFirstName() + " " + student.getLastName(),
        enrolment.getId(),
        enrolment.getProgrammeId(),
        enrolment.getProgrammeVersionId(),
        enrolment.getProgrammeCode(),
        enrolment.getProgrammeName(),
        registration.getAcademicPeriodId(),
        registration.getAcademicPeriodCode(),
        registration.getAcademicPeriodName(),
        registration.getAcademicPeriodStartsOn(),
        registration.getAcademicPeriodEndsOn(),
        registration.getProgrammePeriodNumber(),
        registration.getRegistrationType(),
        registration.getStatus(),
        registration.getStatusReason(),
        registration.getInitiatedAt(),
        registration.getSubmittedAt(),
        registration.getAcademicApprovedAt(),
        registration.getConfirmedAt(),
        registration.isAutomaticallyConfirmed(),
        registration.getRegistrationWindowId(),
        registration.getRegistrationWindowCode(),
        registration.getRegistrationWindowType(),
        registration.getRegistrationWindowOpensAt(),
        registration.getRegistrationWindowClosesAt(),
        registration.getWindowOverrideId(),
        registration.getCompletionPolicyCheckedAt(),
        registration.isLateRegistration(),
        registration.getEligibilityEvidenceJson(),
        registration.getEligibilityCheckedAt(),
        registration.getFinancialClearanceRequestSequence(),
        registration.getFinancialClearanceRequestedAt(),
        registration.getVersion(),
        totalCredits,
        modules.stream()
            .map(
                module ->
                    new RegisteredModuleSummary(
                        module.getId(),
                        module.getCurriculumModuleId(),
                        module.getModuleId(),
                        module.getModuleCode(),
                        module.getModuleName(),
                        module.getCurriculumModuleType(),
                        module.getCreditValue(),
                        module.getMinimumMarkRequired(),
                        module.getSelectionSource()))
            .toList());
  }
}
