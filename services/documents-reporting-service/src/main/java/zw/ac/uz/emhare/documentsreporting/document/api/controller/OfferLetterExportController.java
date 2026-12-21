package zw.ac.uz.emhare.documentsreporting.document.api.controller;

import java.util.UUID;
import java.util.concurrent.Callable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.documentsreporting.document.OfferLetterExportJobs;
import zw.ac.uz.emhare.documentsreporting.document.OfferLetterExportJobs.Job;
import zw.ac.uz.emhare.documentsreporting.document.OfferLetterExportJobs.Page;
import zw.ac.uz.emhare.documentsreporting.document.OfferLetterExportService;
import zw.ac.uz.emhare.documentsreporting.document.OfferLetterExportService.Preview;

/** Staff preview count and deterministic published offer-letter exports. @author Tinashe K */
@RestController
@PermissionGroup(code = "DOCUMENTS_OFFER_LETTERS", name = "Offer letters")
@RequestMapping("/api/documents/offer-letters")
public class OfferLetterExportController {
  private final OfferLetterExportService exportService;
  private final EmhareCurrentUserResolver users;
  private final OfferLetterExportJobs jobs;

  public OfferLetterExportController(
      OfferLetterExportService exportService,
      EmhareCurrentUserResolver users,
      OfferLetterExportJobs jobs) {
    this.jobs = jobs;
    this.exportService = exportService;
    this.users = users;
  }

  @RequiresPermission(
      value = "DOCUMENTS_OFFER_LETTER_EXPORT_READ",
      name = "View offer letter export")
  @GetMapping("/preview-count")
  public Preview preview(
      @RequestParam("intakeId") UUID intakeId, @RequestParam("programmeId") UUID programmeId) {
    return exportService.preview(intakeId, programmeId);
  }

  private UUID actor(Authentication authentication) {
    return users
        .fromAuthentication(authentication)
        .map(user -> user.auditUserId())
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."));
  }

  @RequiresPermission(
      value = "DOCUMENTS_OFFER_LETTER_EXPORT_READ",
      name = "View offer letter export")
  @PostMapping("/jobs")
  @ResponseStatus(org.springframework.http.HttpStatus.ACCEPTED)
  public Job create(
      Authentication authentication,
      @RequestParam UUID intakeId,
      @RequestParam UUID programmeId,
      @RequestParam(defaultValue = "MERGED_PDF") String format) {
    return jobs.create(actor(authentication), intakeId, programmeId, format);
  }

  @RequiresPermission(
      value = "DOCUMENTS_OFFER_LETTER_EXPORT_READ",
      name = "View offer letter export")
  @GetMapping("/jobs")
  public Page list(
      Authentication authentication,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam(defaultValue = "") String search) {
    return jobs.list(actor(authentication), page, size, search);
  }

  @RequiresPermission(
      value = "DOCUMENTS_OFFER_LETTER_EXPORT_READ",
      name = "View offer letter export")
  @GetMapping("/jobs/{id}")
  public Job status(Authentication authentication, @PathVariable UUID id) {
    return jobs.status(actor(authentication), id);
  }

  @RequiresPermission(
      value = "DOCUMENTS_OFFER_LETTER_EXPORT_READ",
      name = "View offer letter export")
  @GetMapping("/jobs/{id}/download")
  public ResponseEntity<byte[]> download(Authentication authentication, @PathVariable UUID id) {
    return response(jobs.download(actor(authentication), id));
  }

  /** Compatibility for staff sessions opened before the asynchronous client rollout. */
  @Deprecated
  @RequiresPermission(
      value = "DOCUMENTS_OFFER_LETTER_EXPORT_READ",
      name = "View offer letter export")
  @GetMapping("/export")
  public Callable<ResponseEntity<byte[]>> export(
      Authentication authentication,
      @RequestParam UUID intakeId,
      @RequestParam UUID programmeId,
      @RequestParam(defaultValue = "MERGED_PDF") String format) {
    UUID owner = actor(authentication);
    return () -> response(jobs.legacy(owner, intakeId, programmeId, format));
  }

  private ResponseEntity<byte[]> response(OfferLetterExportService.ExportFile file) {
    return ResponseEntity.ok()
        .cacheControl(org.springframework.http.CacheControl.noStore())
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.fileName() + "\"")
        .header("X-Content-SHA256", file.checksumSha256())
        .header("X-Document-Count", Integer.toString(file.documentCount()))
        .header(HttpHeaders.CONTENT_TYPE, file.contentType())
        .body(file.bytes());
  }
}
