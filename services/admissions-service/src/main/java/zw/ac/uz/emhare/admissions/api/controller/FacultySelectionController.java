package zw.ac.uz.emhare.admissions.api.controller;

import java.util.*;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.admissions.api.model.AdmissionsDownload;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExportFormat;
import zw.ac.uz.emhare.admissions.reporting.application.FacultySelectionSheet;
import zw.ac.uz.emhare.common.security.permission.*;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/admissions/work-items/selection")
@PermissionGroup(code = "ADMISSIONS_ROLLING_WORKFLOW", name = "Rolling admissions workflow")
public class FacultySelectionController {
  private final CoreIdentityClient identity;
  private final FacultySelectionSheet sheet;

  public FacultySelectionController(CoreIdentityClient identity, FacultySelectionSheet sheet) {
    this.identity = identity;
    this.sheet = sheet;
  }

  private static final String ACCESS =
      "hasAnyAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW','PERM_ADMISSIONS_ACADEMIC_UNIT_RECOMMEND','PERM_ADMISSIONS_CASE_READ')";

  @GetMapping("/{kind:units|programmes}")
  @PreAuthorize(ACCESS)
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
    "ADMISSIONS_CASE_READ"
  })
  public FacultySelectionSheet.Options lookup(
      Authentication authentication,
      @PathVariable String kind,
      @RequestParam(required = false) UUID parentId,
      @RequestParam(defaultValue = "") String search,
      @RequestParam(required = false) List<UUID> ids,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    return sheet.options(
        identity.syncCurrentUser(authentication),
        kind.equals("programmes"),
        parentId,
        search,
        ids,
        page,
        size);
  }

  @PostMapping("/{format:pdf|csv|xlsx}")
  @PreAuthorize(ACCESS)
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
    "ADMISSIONS_CASE_READ"
  })
  public ResponseEntity<byte[]> download(
      Authentication authentication,
      @PathVariable String format,
      @RequestParam Map<String, String> filters) {
    return AdmissionsDownload.attachment(
        sheet.export(
            identity.syncCurrentUser(authentication),
            filters,
            AdmissionsDetailedExportFormat.from(format)));
  }

  /** Preference ranks present in the caller's selection list, for the Choice filter. */
  @GetMapping("/choices")
  @PreAuthorize(ACCESS)
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
    "ADMISSIONS_CASE_READ"
  })
  public List<FacultySelectionSheet.ChoiceOption> choices(
      Authentication authentication,
      @RequestParam(required = false) UUID academicUnitId,
      @RequestParam(required = false) UUID programmeId,
      @RequestParam(required = false) UUID intakeId) {
    return sheet.choices(
        identity.syncCurrentUser(authentication), academicUnitId, programmeId, intakeId);
  }
}
