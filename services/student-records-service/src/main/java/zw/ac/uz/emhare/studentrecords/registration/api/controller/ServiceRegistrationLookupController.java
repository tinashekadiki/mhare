package zw.ac.uz.emhare.studentrecords.registration.api.controller;

import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.ServiceRegistrationLookupRepository;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.ServiceRegistrationLookupRepository.ServiceRegistration;

/**
 * @author Tinashe K
 */
@RestController
@zw.ac.uz.emhare.common.security.permission.PermissionGroup(
    code = "STUDENT_RECORDS_REGISTERS",
    name = "Student registers")
public class ServiceRegistrationLookupController {
  private final ServiceRegistrationLookupRepository repository;

  public ServiceRegistrationLookupController(ServiceRegistrationLookupRepository repository) {
    this.repository = repository;
  }

  public record LookupPage(List<ServiceRegistration> items, long totalElements) {}

  @PreAuthorize(
      "hasAnyAuthority('PERM_ACCOMMODATION_APPLICATION_SUBMIT','PERM_DINING_ASSIGNMENT_PREPARE','PERM_DINING_DIETARY_RECORD','PERM_DINING_ATTENDANCE_CAPTURE')")
  @DeclaresPermissions({
    "ACCOMMODATION_APPLICATION_SUBMIT",
    "DINING_ASSIGNMENT_PREPARE",
    "DINING_DIETARY_RECORD",
    "DINING_ATTENDANCE_CAPTURE"
  })
  @GetMapping("/api/student-records/lookups/serviceRegistrations")
  @RegistrationNumberLookup
  public LookupPage registrations(
      @RequestParam(defaultValue = "") String search,
      @RequestParam(required = false) UUID academicPeriodId,
      @RequestParam(required = false) List<UUID> ids,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    if (ids != null && ids.size() > 100)
      throw new IllegalArgumentException("Select at most 100 registrations.");
    var results =
        repository.confirmed(
            RegisterQuery.pattern(search.trim(), false),
            academicPeriodId,
            ids != null,
            ids == null ? List.of() : ids,
            RegisterQuery.page(page, size));
    return new LookupPage(results.getContent(), results.getTotalElements());
  }
}
