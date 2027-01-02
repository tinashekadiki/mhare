package zw.ac.uz.emhare.studentrecords.registration.api.controller;

import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.studentrecords.conversion.StudentConversionSummary;
import zw.ac.uz.emhare.studentrecords.registration.RegistrationSummary;
import zw.ac.uz.emhare.studentrecords.registration.StudentOperationsRegister;
import zw.ac.uz.emhare.studentrecords.registration.StudentOperationsRegister.QueuePage;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/student-records")
@PermissionGroup(code = "STUDENT_RECORDS_REGISTERS", name = "Student registers")
public class StudentOperationsRegisterController {
  private final StudentOperationsRegister register;

  public StudentOperationsRegisterController(StudentOperationsRegister register) {
    this.register = register;
  }

  @PreAuthorize(
      "hasAuthority('PERM_STUDENT_RECORDS_REGISTRATION_MANAGE') or"
          + " hasAuthority('PERM_STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW') or"
          + " hasAuthority('PERM_STUDENT_RECORDS_AMENDMENT_REQUEST')")
  @DeclaresPermissions({
    "STUDENT_RECORDS_REGISTRATION_MANAGE",
    "STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW",
    "STUDENT_RECORDS_AMENDMENT_REQUEST"
  })
  @GetMapping("/registrations/register")
  @RegistrationNumberLookup
  public QueuePage<RegistrationSummary> registrations(
      @RequestParam(required = false) UUID academicPeriodId,
      @RequestParam(defaultValue = "ALL") String status,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> params) {
    return register.registrations(academicPeriodId, status, page, size, params);
  }

  @PreAuthorize("hasAuthority('PERM_STUDENT_RECORDS_CONVERSION_MANAGE')")
  @DeclaresPermissions("STUDENT_RECORDS_CONVERSION_MANAGE")
  @GetMapping("/conversions/register")
  @RegistrationNumberLookup
  public QueuePage<StudentConversionSummary> conversions(
      @RequestParam(defaultValue = "ALL") String status,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> params) {
    return register.conversions(status, page, size, params);
  }

  @PreAuthorize(
      """
      hasAuthority('PERM_STUDENT_RECORDS_CONVERSION_MANAGE') and
      (hasAuthority('PERM_STUDENT_RECORDS_REGISTRATION_MANAGE') or
      hasAuthority('PERM_STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW') or
      hasAuthority('PERM_STUDENT_RECORDS_AMENDMENT_REQUEST'))
      """)
  @DeclaresPermissions({
    "STUDENT_RECORDS_CONVERSION_MANAGE",
    "STUDENT_RECORDS_REGISTRATION_MANAGE",
    "STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW",
    "STUDENT_RECORDS_AMENDMENT_REQUEST"
  })
  @GetMapping("/reports/overview")
  public StudentOperationsRegister.Dashboard overview(
      @RequestParam(required = false) UUID academicPeriodId) {
    return register.overview(academicPeriodId);
  }
}
