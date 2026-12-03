package zw.ac.uz.emhare.studentrecords.registration.eligibility.api.controller;

import jakarta.validation.Valid;
import java.time.Instant;
import java.util.UUID;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.RegistrationEligibilityProjectionService;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.api.model.RegistrationEligibilityProjectionRequests.FinancialClearanceProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.api.model.RegistrationEligibilityProjectionRequests.ModuleResultProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.api.model.RegistrationEligibilityProjectionRequests.ProgressionProjection;

/**
 * Receives versioned eligibility facts from Assessment and Finance integrations. @author Tinashe K
 */
@RestController
@PermissionGroup(code = "STUDENT_RECORDS_PROJECTIONS", name = "Registration projections")
@RequestMapping("/api/student-records/registration-eligibility/projections")
public class RegistrationEligibilityProjectionController {
  private final RegistrationEligibilityProjectionService service;

  public RegistrationEligibilityProjectionController(
      RegistrationEligibilityProjectionService service) {
    this.service = service;
  }

  @RequiresPermission(
      value = "CORE_AUTHORIZATION_SYNC",
      name = "Manage authorization synchronization",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/module-results")
  public ProjectionReceipt moduleResult(@Valid @RequestBody ModuleResultProjection command) {
    var projection = service.project(command);
    return new ProjectionReceipt(
        projection.getId(),
        projection.getSourceResultId(),
        projection.getSourceVersion(),
        projection.getPublishedAt());
  }

  @RequiresPermission(
      value = "CORE_AUTHORIZATION_SYNC",
      name = "Manage authorization synchronization",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/progression")
  public ProjectionReceipt progression(@Valid @RequestBody ProgressionProjection command) {
    var projection = service.project(command);
    return new ProjectionReceipt(
        projection.getId(),
        projection.getSourceDecisionId(),
        projection.getSourceVersion(),
        projection.getDecidedAt());
  }

  @RequiresPermission(
      value = "CORE_AUTHORIZATION_SYNC",
      name = "Manage authorization synchronization",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/financial-clearance")
  public ProjectionReceipt financialClearance(
      @Valid @RequestBody FinancialClearanceProjection command) {
    var projection = service.project(command);
    return new ProjectionReceipt(
        projection.getId(),
        projection.getSourceClearanceId(),
        projection.getSourceVersion(),
        projection.getCheckedAt());
  }

  public record ProjectionReceipt(
      UUID id, UUID sourceId, long sourceVersion, Instant effectiveAt) {}
}
