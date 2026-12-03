package zw.ac.uz.emhare.studentrecords.registration.capacity.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.studentrecords.registration.capacity.ModuleCapacityService;

/**
 * Receives versioned Academic Setup capacity facts; administrators cannot edit occupancy. @author
 * Tinashe K
 */
@RestController
@PermissionGroup(code = "STUDENT_RECORDS_PROJECTIONS", name = "Registration projections")
@RequestMapping("/api/student-records/registration-capacities")
public class ModuleCapacityProjectionController {
  private final ModuleCapacityService service;

  public ModuleCapacityProjectionController(ModuleCapacityService service) {
    this.service = service;
  }

  @RequiresPermission(
      value = "CORE_AUTHORIZATION_SYNC",
      name = "Manage authorization synchronization",
      risk = PermissionRisk.CRITICAL)
  @PutMapping("/projection")
  public ProjectionSummary project(@Valid @RequestBody Projection request) {
    var p =
        service.project(
            request.academicPeriodId(),
            request.curriculumModuleId(),
            request.moduleId(),
            request.capacityLimit(),
            request.sourceService(),
            request.sourceVersion());
    return new ProjectionSummary(
        p.getId(),
        p.getAcademicPeriodId(),
        p.getCurriculumModuleId(),
        p.getModuleId(),
        p.getCapacityLimit(),
        p.getSourceService(),
        p.getSourceVersion(),
        p.getProjectedAt());
  }

  public record Projection(
      @NotNull UUID academicPeriodId,
      @NotNull UUID curriculumModuleId,
      @NotNull UUID moduleId,
      @Min(1) int capacityLimit,
      @NotBlank String sourceService,
      @Min(0) long sourceVersion) {}

  public record ProjectionSummary(
      UUID id,
      UUID academicPeriodId,
      UUID curriculumModuleId,
      UUID moduleId,
      int capacityLimit,
      String sourceService,
      long sourceVersion,
      java.time.Instant projectedAt) {}
}
