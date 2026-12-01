package zw.ac.uz.emhare.studentrecords.registration.attempt;

import java.time.Clock;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.*;
import zw.ac.uz.emhare.studentrecords.registration.attempt.domain.model.ModuleAttemptRequirement;
import zw.ac.uz.emhare.studentrecords.registration.attempt.infrastructure.persistence.ModuleAttemptRequirementRepository;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.*;

/**
 * @author Tinashe K
 */
@Service
public class ModuleAttemptRequirementService {
  private final ModuleAttemptRequirementRepository repository;
  private final StudentProfileRepository students;
  private final StudentProgrammeEnrolmentRepository enrolments;
  private final Clock clock;

  public ModuleAttemptRequirementService(
      ModuleAttemptRequirementRepository repository,
      StudentProfileRepository students,
      StudentProgrammeEnrolmentRepository enrolments,
      Clock clock) {
    this.repository = repository;
    this.students = students;
    this.enrolments = enrolments;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public Map<UUID, ModuleSelectionSource> requiredSources(RegistrationSession registration) {
    return requiredSources(
        registration.getStudent().getId(),
        registration.getProgrammeEnrolment().getId(),
        registration.getAcademicPeriodId());
  }

  @Transactional(readOnly = true)
  public Map<UUID, ModuleSelectionSource> requiredSources(
      UUID studentId, UUID enrolmentId, UUID periodId) {
    Map<UUID, ModuleSelectionSource> result = new LinkedHashMap<>();
    for (var requirement :
        repository
            .findAllByStudentIdAndProgrammeEnrolmentIdAndAcademicPeriodIdAndStatusAndDeletedAtIsNull(
                studentId, enrolmentId, periodId, ModuleAttemptRequirement.Status.REQUIRED))
      result.put(
          requirement.getCurriculumModuleId(),
          requirement.getRequirementType() == ModuleAttemptRequirement.Type.REPEAT
              ? ModuleSelectionSource.REPEAT
              : ModuleSelectionSource.CARRY);
    return result;
  }

  @Transactional
  public void fulfill(RegistrationSession registration, List<RegistrationModule> modules) {
    Set<UUID> registered = new HashSet<>();
    modules.forEach(module -> registered.add(module.getCurriculumModuleId()));
    var requirements =
        repository
            .findAllByStudentIdAndProgrammeEnrolmentIdAndAcademicPeriodIdAndStatusAndDeletedAtIsNull(
                registration.getStudent().getId(),
                registration.getProgrammeEnrolment().getId(),
                registration.getAcademicPeriodId(),
                ModuleAttemptRequirement.Status.REQUIRED);
    for (var requirement : requirements) {
      if (!registered.contains(requirement.getCurriculumModuleId()))
        throw new IllegalStateException(
            "Required "
                + requirement.getRequirementType().name().toLowerCase(Locale.ROOT)
                + " Module "
                + requirement.getModuleCode()
                + " is missing.");
      requirement.fulfill(registration, clock.instant());
    }
  }

  @Transactional
  public ModuleAttemptRequirement project(
      UUID studentId,
      UUID enrolmentId,
      UUID periodId,
      UUID curriculumId,
      UUID moduleId,
      String code,
      String name,
      java.math.BigDecimal credits,
      ModuleAttemptRequirement.Type type,
      UUID resultId,
      UUID decisionId,
      long sourceVersion) {
    var existing =
        repository
            .findBySourceResultIdAndRequirementTypeAndDeletedAtIsNull(resultId, type)
            .orElse(null);
    if (existing != null) return existing;
    var student =
        students
            .findByIdAndDeletedAtIsNull(studentId)
            .orElseThrow(() -> new IllegalArgumentException("Student was not found."));
    var enrolment =
        enrolments
            .findByIdAndDeletedAtIsNull(enrolmentId)
            .orElseThrow(() -> new IllegalArgumentException("Programme enrolment was not found."));
    return repository.save(
        new ModuleAttemptRequirement(
            student,
            enrolment,
            periodId,
            curriculumId,
            moduleId,
            code,
            name,
            credits,
            type,
            resultId,
            decisionId,
            sourceVersion,
            clock.instant()));
  }
}
