package zw.ac.uz.emhare.studentrecords.registration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.studentrecords.registration.attempt.ModuleAttemptRequirementService;
import zw.ac.uz.emhare.studentrecords.registration.attempt.api.controller.ModuleAttemptProjectionController;
import zw.ac.uz.emhare.studentrecords.registration.attempt.domain.model.ModuleAttemptRequirement;
import zw.ac.uz.emhare.studentrecords.registration.capacity.ModuleCapacityService;
import zw.ac.uz.emhare.studentrecords.registration.capacity.api.controller.ModuleCapacityProjectionController;
import zw.ac.uz.emhare.studentrecords.registration.capacity.domain.model.ModuleCapacityProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.RegistrationEligibilityProjectionService;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.api.controller.RegistrationEligibilityProjectionController;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.api.model.RegistrationEligibilityProjectionRequests.FinancialClearanceProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.api.model.RegistrationEligibilityProjectionRequests.ModuleResultProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.api.model.RegistrationEligibilityProjectionRequests.ProgressionProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentFinancialClearanceProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentModuleResultProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentProgressionProjection;

/**
 * @author Tinashe K
 */
class RegistrationProjectionControllersTest {

  @Test
  void mapsModuleAttemptProjectionToItsStableReceipt() {
    ModuleAttemptRequirementService service = mock(ModuleAttemptRequirementService.class);
    ModuleAttemptProjectionController controller = new ModuleAttemptProjectionController(service);
    UUID studentId = UUID.randomUUID();
    UUID enrolmentId = UUID.randomUUID();
    UUID periodId = UUID.randomUUID();
    UUID curriculumId = UUID.randomUUID();
    UUID moduleId = UUID.randomUUID();
    UUID sourceResultId = UUID.randomUUID();
    ModuleAttemptProjectionController.Projection command =
        new ModuleAttemptProjectionController.Projection(
            studentId,
            enrolmentId,
            periodId,
            curriculumId,
            moduleId,
            "CSC201",
            "Algorithms",
            BigDecimal.valueOf(12),
            ModuleAttemptRequirement.Type.REPEAT,
            sourceResultId,
            UUID.randomUUID(),
            3);
    ModuleAttemptRequirement requirement = mock(ModuleAttemptRequirement.class);
    UUID requirementId = UUID.randomUUID();
    when(requirement.getId()).thenReturn(requirementId);
    when(requirement.getCurriculumModuleId()).thenReturn(curriculumId);
    when(requirement.getModuleId()).thenReturn(moduleId);
    when(requirement.getModuleCode()).thenReturn("CSC201");
    when(requirement.getRequirementType()).thenReturn(ModuleAttemptRequirement.Type.REPEAT);
    when(requirement.getStatus()).thenReturn(ModuleAttemptRequirement.Status.REQUIRED);
    when(service.project(
            studentId,
            enrolmentId,
            periodId,
            curriculumId,
            moduleId,
            "CSC201",
            "Algorithms",
            BigDecimal.valueOf(12),
            ModuleAttemptRequirement.Type.REPEAT,
            sourceResultId,
            command.sourceDecisionId(),
            3))
        .thenReturn(requirement);

    var receipt = controller.project(command);

    assertEquals(requirementId, receipt.id());
    assertEquals(ModuleAttemptRequirement.Status.REQUIRED, receipt.status());
  }

  @Test
  void mapsCapacityProjectionToItsVersionedReceipt() {
    ModuleCapacityService service = mock(ModuleCapacityService.class);
    ModuleCapacityProjectionController controller = new ModuleCapacityProjectionController(service);
    UUID periodId = UUID.randomUUID();
    UUID curriculumId = UUID.randomUUID();
    UUID moduleId = UUID.randomUUID();
    Instant projectedAt = Instant.parse("2026-08-30T10:00:00Z");
    ModuleCapacityProjectionController.Projection command =
        new ModuleCapacityProjectionController.Projection(
            periodId, curriculumId, moduleId, 40, "ACADEMIC_SETUP", 2);
    ModuleCapacityProjection projection = mock(ModuleCapacityProjection.class);
    UUID projectionId = UUID.randomUUID();
    when(projection.getId()).thenReturn(projectionId);
    when(projection.getAcademicPeriodId()).thenReturn(periodId);
    when(projection.getCurriculumModuleId()).thenReturn(curriculumId);
    when(projection.getModuleId()).thenReturn(moduleId);
    when(projection.getCapacityLimit()).thenReturn(40);
    when(projection.getSourceService()).thenReturn("ACADEMIC_SETUP");
    when(projection.getSourceVersion()).thenReturn(2L);
    when(projection.getProjectedAt()).thenReturn(projectedAt);
    when(service.project(periodId, curriculumId, moduleId, 40, "ACADEMIC_SETUP", 2))
        .thenReturn(projection);

    var receipt = controller.project(command);

    assertEquals(projectionId, receipt.id());
    assertEquals(projectedAt, receipt.projectedAt());
  }

  @Test
  void mapsAllEligibilityProjectionReceipts() {
    RegistrationEligibilityProjectionService service =
        mock(RegistrationEligibilityProjectionService.class);
    RegistrationEligibilityProjectionController controller =
        new RegistrationEligibilityProjectionController(service);
    UUID studentId = UUID.randomUUID();
    UUID moduleId = UUID.randomUUID();
    UUID enrolmentId = UUID.randomUUID();
    UUID periodId = UUID.randomUUID();
    Instant at = Instant.parse("2026-08-30T10:00:00Z");

    UUID resultSourceId = UUID.randomUUID();
    ModuleResultProjection resultCommand =
        new ModuleResultProjection(
            studentId,
            moduleId,
            UUID.randomUUID(),
            "CSC201",
            BigDecimal.valueOf(65),
            true,
            resultSourceId,
            2,
            at);
    StudentModuleResultProjection result = mock(StudentModuleResultProjection.class);
    when(result.getId()).thenReturn(UUID.randomUUID());
    when(result.getSourceResultId()).thenReturn(resultSourceId);
    when(result.getSourceVersion()).thenReturn(2L);
    when(result.getPublishedAt()).thenReturn(at);
    when(service.project(resultCommand)).thenReturn(result);
    assertEquals(resultSourceId, controller.moduleResult(resultCommand).sourceId());

    UUID decisionSourceId = UUID.randomUUID();
    ProgressionProjection progressionCommand =
        new ProgressionProjection(
            studentId, enrolmentId, 1, 2, "PROCEED", true, decisionSourceId, 3, at);
    StudentProgressionProjection progression = mock(StudentProgressionProjection.class);
    when(progression.getId()).thenReturn(UUID.randomUUID());
    when(progression.getSourceDecisionId()).thenReturn(decisionSourceId);
    when(progression.getSourceVersion()).thenReturn(3L);
    when(progression.getDecidedAt()).thenReturn(at);
    when(service.project(progressionCommand)).thenReturn(progression);
    assertEquals(decisionSourceId, controller.progression(progressionCommand).sourceId());

    UUID clearanceSourceId = UUID.randomUUID();
    FinancialClearanceProjection clearanceCommand =
        new FinancialClearanceProjection(
            studentId, enrolmentId, periodId, true, "CLEARED", "Paid", clearanceSourceId, 4, at);
    StudentFinancialClearanceProjection clearance = mock(StudentFinancialClearanceProjection.class);
    when(clearance.getId()).thenReturn(UUID.randomUUID());
    when(clearance.getSourceClearanceId()).thenReturn(clearanceSourceId);
    when(clearance.getSourceVersion()).thenReturn(4L);
    when(clearance.getCheckedAt()).thenReturn(at);
    when(service.project(clearanceCommand)).thenReturn(clearance);
    assertEquals(clearanceSourceId, controller.financialClearance(clearanceCommand).sourceId());

    verify(service).project(resultCommand);
    verify(service).project(progressionCommand);
    verify(service).project(clearanceCommand);
  }
}
