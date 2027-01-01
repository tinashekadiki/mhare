package zw.ac.uz.emhare.admissions.api.controller;

import java.util.*;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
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

  @PostMapping(value = "/pdf", produces = "application/pdf")
  @PreAuthorize(ACCESS)
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
    "ADMISSIONS_CASE_READ"
  })
  public ResponseEntity<byte[]> download(
      Authentication authentication, @RequestParam Map<String, String> filters) {
    var file = sheet.pdf(identity.syncCurrentUser(authentication), filters);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment()
                .filename(file.fileName(), java.nio.charset.StandardCharsets.UTF_8)
                .build()
                .toString())
        .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION)
        .body(file.content());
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
