package zw.ac.uz.emhare.studentrecords.registration.attempt.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.studentrecords.registration.attempt.ModuleAttemptRequirementService;
import zw.ac.uz.emhare.studentrecords.registration.attempt.domain.model.ModuleAttemptRequirement;

/** Receives idempotent carry/repeat facts projected by Assessment and Results. @author Tinashe K */
@RestController
@PermissionGroup(code = "STUDENT_RECORDS_PROJECTIONS", name = "Registration projections")
@RequestMapping("/api/student-records/module-attempt-requirements")
public class ModuleAttemptProjectionController {
  private final ModuleAttemptRequirementService service;

  public ModuleAttemptProjectionController(ModuleAttemptRequirementService service) {
    this.service = service;
  }

  @RequiresPermission(
      value = "CORE_AUTHORIZATION_SYNC",
      name = "Manage authorization synchronization",
      risk = PermissionRisk.CRITICAL)
  @PutMapping("/projection")
  public ProjectionSummary project(@Valid @RequestBody Projection request) {
    var r =
        service.project(
            request.studentId(),
            request.programmeEnrolmentId(),
            request.academicPeriodId(),
            request.curriculumModuleId(),
            request.moduleId(),
            request.moduleCode(),
            request.moduleName(),
            request.creditValue(),
            request.requirementType(),
            request.sourceResultId(),
            request.sourceDecisionId(),
            request.sourceVersion());
    return new ProjectionSummary(
        r.getId(),
        r.getCurriculumModuleId(),
        r.getModuleId(),
        r.getModuleCode(),
        r.getRequirementType(),
        r.getStatus());
  }

  public record Projection(
      @NotNull UUID studentId,
      @NotNull UUID programmeEnrolmentId,
      @NotNull UUID academicPeriodId,
      @NotNull UUID curriculumModuleId,
      @NotNull UUID moduleId,
      @NotBlank String moduleCode,
      @NotBlank String moduleName,
      @NotNull @DecimalMin("0.01") BigDecimal creditValue,
      @NotNull ModuleAttemptRequirement.Type requirementType,
      @NotNull UUID sourceResultId,
      UUID sourceDecisionId,
      @Min(0) long sourceVersion) {}

  public record ProjectionSummary(
      UUID id,
      UUID curriculumModuleId,
      UUID moduleId,
      String moduleCode,
      ModuleAttemptRequirement.Type requirementType,
      ModuleAttemptRequirement.Status status) {}
}
