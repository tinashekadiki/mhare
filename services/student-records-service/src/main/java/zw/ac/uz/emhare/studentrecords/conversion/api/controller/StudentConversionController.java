package zw.ac.uz.emhare.studentrecords.conversion.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.studentrecords.conversion.*;
import zw.ac.uz.emhare.studentrecords.conversion.StudentConversionService;
import zw.ac.uz.emhare.studentrecords.conversion.StudentConversionSummary;
import zw.ac.uz.emhare.studentrecords.conversion.api.model.*;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "STUDENT_RECORDS_CONVERSIONS", name = "Student conversions")
@RequestMapping("/api/student-records/conversions")
public class StudentConversionController {
  private final StudentConversionService conversionService;
  private final EmhareCurrentUserResolver currentUserResolver;

  public StudentConversionController(
      StudentConversionService conversionService, EmhareCurrentUserResolver currentUserResolver) {
    this.conversionService = conversionService;
    this.currentUserResolver = currentUserResolver;
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_CONVERSION_MANAGE",
      name = "Student records conversion manage",
      risk = PermissionRisk.ELEVATED)
  @GetMapping
  public List<StudentConversionSummary> listConversions() {
    return conversionService.listConversions();
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_CONVERSION_MANAGE",
      name = "Student records conversion manage",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/{conversionRequestId}/retry")
  public StudentConversionSummary retryConversion(
      Authentication authentication,
      @PathVariable UUID conversionRequestId,
      @Valid @RequestBody RetryStudentConversionRequest request) {
    UUID actorUserId =
        currentUserResolver
            .fromAuthentication(authentication)
            .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
            .auditUserId();
    return conversionService.retryProvisioning(conversionRequestId, request.reason(), actorUserId);
  }
}
