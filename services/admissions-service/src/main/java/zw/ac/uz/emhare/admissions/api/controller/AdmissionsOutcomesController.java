package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.HandlerMapping;
import zw.ac.uz.emhare.admissions.api.model.AdmissionsDownload;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExportFormat;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsOutcomesService;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsOutcomesRegister;
import zw.ac.uz.emhare.common.security.RegistrationNumberLookup;
import zw.ac.uz.emhare.common.security.permission.*;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping({
  "/api/admissions/work-items/outcomes",
  "/api/admissions/work-items/accepted-students"
})
@PermissionGroup(code = "ADMISSIONS_ROLLING_WORKFLOW", name = "Rolling admissions workflow")
public class AdmissionsOutcomesController {
  private static final String READ =
      "hasAnyAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW','PERM_ADMISSIONS_CASE_READ')";
  private final CoreIdentityClient identity;
  private final AdmissionsOutcomesService service;

  public AdmissionsOutcomesController(
      CoreIdentityClient identity, AdmissionsOutcomesService service) {
    this.identity = identity;
    this.service = service;
  }

  @GetMapping
  @PreAuthorize(READ)
  @DeclaresPermissions({"ADMISSIONS_APPLICATION_REVIEW", "ADMISSIONS_CASE_READ"})
  @RegistrationNumberLookup
  public AdmissionsOutcomesRegister.Page outcomes(
      Authentication authentication,
      HttpServletRequest request,
      @RequestParam Map<String, String> filters,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    return service.outcomes(
        identity.syncCurrentUser(authentication), scope(request, filters), page, size);
  }

  @GetMapping("/{kind:units|programmes}")
  @PreAuthorize(READ)
  @DeclaresPermissions({"ADMISSIONS_APPLICATION_REVIEW", "ADMISSIONS_CASE_READ"})
  public AdmissionsOutcomesRegister.Options options(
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

  private static Map<String, String> scope(
      HttpServletRequest request, Map<String, String> filters) {
    var register = (String) request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
    if (register.contains("/accepted-students")) filters.put("outcome", "ACCEPTED");
    return filters;
  }

  @PostMapping("/{format:pdf|csv|xlsx}")
  @PreAuthorize(
      "hasAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW') or"
          + " (hasAuthority('PERM_ADMISSIONS_CASE_READ') and"
          + " hasAuthority('PERM_ADMISSIONS_REPORT_EXPORT'))")
  @DeclaresPermissions({
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_CASE_READ",
    "ADMISSIONS_REPORT_EXPORT"
  })
  @RegistrationNumberLookup
  public ResponseEntity<byte[]> download(
      Authentication authentication,
      HttpServletRequest request,
      @PathVariable String format,
      @RequestParam Map<String, String> filters)
      throws IOException {
    return AdmissionsDownload.attachment(
        service.export(
            identity.syncCurrentUser(authentication),
            scope(request, filters),
            AdmissionsDetailedExportFormat.from(format)));
  }
}
