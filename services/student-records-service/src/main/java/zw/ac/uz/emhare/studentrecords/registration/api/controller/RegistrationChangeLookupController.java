package zw.ac.uz.emhare.studentrecords.registration.api.controller;

import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationChangeLookupRepository;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationChangeLookupRepository.EnrolmentOption;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationChangeLookupRepository.RegistrationOption;

/**
 * @author Tinashe K
 */
@RestController
@zw.ac.uz.emhare.common.security.permission.PermissionGroup(
    code = "STUDENT_RECORDS_REGISTERS",
    name = "Student registers")
@RequestMapping("/api/student-records/lookups")
public class RegistrationChangeLookupController {
  private final RegistrationChangeLookupRepository repository;

  public RegistrationChangeLookupController(RegistrationChangeLookupRepository repository) {
    this.repository = repository;
  }

  public record LookupPage<T>(List<T> items, long totalElements) {}

  @PreAuthorize("hasAuthority('PERM_STUDENT_RECORDS_AMENDMENT_REQUEST')")
  @DeclaresPermissions("STUDENT_RECORDS_AMENDMENT_REQUEST")
  @GetMapping("/confirmedRegistrations")
  @RegistrationNumberLookup
  public LookupPage<RegistrationOption> confirmed(
      @RequestParam(defaultValue = "") String search,
      @RequestParam(required = false) List<UUID> ids,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    var records =
        repository.confirmed(
            RegisterQuery.pattern(search.trim(), false),
            ids != null,
            selection(ids),
            RegisterQuery.page(page, size));
    return new LookupPage<>(records.getContent(), records.getTotalElements());
  }

  @PreAuthorize("hasAuthority('PERM_STUDENT_RECORDS_TRANSFER_REQUEST')")
  @DeclaresPermissions("STUDENT_RECORDS_TRANSFER_REQUEST")
  @GetMapping("/transferEnrolments")
  @RegistrationNumberLookup
  public LookupPage<EnrolmentOption> active(
      @RequestParam(defaultValue = "") String search,
      @RequestParam(required = false) List<UUID> ids,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    var records =
        repository.active(
            RegisterQuery.pattern(search.trim(), false),
            ids != null,
            selection(ids),
            RegisterQuery.page(page, size));
    return new LookupPage<>(records.getContent(), records.getTotalElements());
  }

  @PreAuthorize("hasAuthority('PERM_STUDENT_RECORDS_AMENDMENT_REQUEST')")
  @DeclaresPermissions("STUDENT_RECORDS_AMENDMENT_REQUEST")
  @GetMapping("/confirmedRegistrations/{registrationId}/modules")
  public List<UUID> moduleIds(@PathVariable UUID registrationId) {
    return repository.moduleIds(registrationId);
  }

  private static List<UUID> selection(List<UUID> ids) {
    if (ids == null) return List.of();
    if (ids.size() > 100) throw new IllegalArgumentException("Select at most 100 records.");
    return ids;
  }
}
