package zw.ac.uz.emhare.admissions.api.controller;

import java.io.IOException;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.admissions.reporting.application.AcceptedStudentsService;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AcceptedStudentsRegister;
import zw.ac.uz.emhare.common.security.permission.*;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/admissions/work-items/accepted-students")
@PermissionGroup(code = "ADMISSIONS_ROLLING_WORKFLOW", name = "Rolling admissions workflow")
public class AcceptedStudentsController {
  private static final String READ =
      "hasAnyAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW','PERM_ADMISSIONS_CASE_READ')";
  private final CoreIdentityClient identity;
  private final AcceptedStudentsService service;

  public AcceptedStudentsController(CoreIdentityClient identity, AcceptedStudentsService service) {
    this.identity = identity;
    this.service = service;
  }

  @GetMapping
  @PreAuthorize(READ)
  @DeclaresPermissions({"ADMISSIONS_APPLICATION_REVIEW", "ADMISSIONS_CASE_READ"})
  public AcceptedStudentsRegister.Page students(
      Authentication authentication,
      @RequestParam Map<String, String> filters,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    return service.students(identity.syncCurrentUser(authentication), filters, page, size);
  }

  @GetMapping("/{kind:units|programmes}")
  @PreAuthorize(READ)
  @DeclaresPermissions({"ADMISSIONS_APPLICATION_REVIEW", "ADMISSIONS_CASE_READ"})
  public AcceptedStudentsRegister.Options options(
      Authentication authentication,
      @PathVariable String kind,
      @RequestParam(required = false) UUID parentId,
      @RequestParam(defaultValue = "") String search,
      @RequestParam(required = false) List<UUID> ids,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    return service.options(
        identity.syncCurrentUser(authentication),
        kind.equals("programmes"),
        parentId,
        search,
        ids,
        page,
        size);
  }

  @PostMapping(value = "/pdf", produces = "application/pdf")
  @PreAuthorize(
      "hasAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW') or (hasAuthority('PERM_ADMISSIONS_CASE_READ') and hasAuthority('PERM_ADMISSIONS_REPORT_EXPORT'))")
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_CASE_READ",
    "ADMISSIONS_REPORT_EXPORT"
  })
  public ResponseEntity<byte[]> download(
      Authentication authentication, @RequestParam Map<String, String> filters) throws IOException {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=accepted-students.pdf")
        .body(service.pdf(identity.syncCurrentUser(authentication), filters));
  }
}
