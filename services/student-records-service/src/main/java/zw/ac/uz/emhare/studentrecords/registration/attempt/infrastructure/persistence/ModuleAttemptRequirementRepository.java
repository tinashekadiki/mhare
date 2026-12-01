package zw.ac.uz.emhare.studentrecords.registration.attempt.infrastructure.persistence;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.studentrecords.registration.attempt.domain.model.ModuleAttemptRequirement;

/**
 * @author Tinashe K
 */
public interface ModuleAttemptRequirementRepository
    extends JpaRepository<ModuleAttemptRequirement, UUID> {
  List<ModuleAttemptRequirement>
      findAllByStudentIdAndProgrammeEnrolmentIdAndAcademicPeriodIdAndStatusAndDeletedAtIsNull(
          UUID studentId, UUID enrolmentId, UUID periodId, ModuleAttemptRequirement.Status status);

  Optional<ModuleAttemptRequirement> findBySourceResultIdAndRequirementTypeAndDeletedAtIsNull(
      UUID sourceResultId, ModuleAttemptRequirement.Type requirementType);
}
