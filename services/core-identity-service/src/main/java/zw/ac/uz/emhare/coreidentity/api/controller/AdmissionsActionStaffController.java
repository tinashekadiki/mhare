package zw.ac.uz.emhare.coreidentity.api.controller;

import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.coreidentity.authorization.AdmissionsActionStaff;
import zw.ac.uz.emhare.coreidentity.authorization.AdmissionsActionStaff.Task;

/** A bounded staff handoff for the Admissions case workspace. @author Tinashe K */
@RestController
@PermissionGroup(code = "CORE_USERS", name = "Users")
public class AdmissionsActionStaffController {
  private final AdmissionsActionStaff staff;

  public AdmissionsActionStaffController(AdmissionsActionStaff staff) {
    this.staff = staff;
  }

  @GetMapping("/api/core/admissions/action-staff")
  @PreAuthorize(
      "@coreRbac.hasAcrossScopes(authentication,'ADMISSIONS_APPLICATION_REVIEW') or "
          + "@coreRbac.hasAcrossScopes(authentication,'ADMISSIONS_CASE_READ') or "
          + "@coreRbac.hasAcrossScopes(authentication,'ADMISSIONS_RESEARCH_CASE_READ') or "
          + "@coreRbac.hasAcrossScopes(authentication,'ADMISSIONS_ACADEMIC_UNIT_RECOMMEND')")
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_CASE_READ",
    "ADMISSIONS_RESEARCH_CASE_READ",
    "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND"
  })
  public List<String> names(
      @RequestParam String task,
      @RequestParam(required = false) UUID unit,
      @RequestParam(required = false) UUID claimant,
      @RequestParam(defaultValue = "false") boolean research) {
    return staff.names(Task.valueOf(task), unit, claimant, research);
  }
}
