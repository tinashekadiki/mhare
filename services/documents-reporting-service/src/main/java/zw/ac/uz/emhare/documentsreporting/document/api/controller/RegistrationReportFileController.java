package zw.ac.uz.emhare.documentsreporting.document.api.controller;

import java.util.*;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.services.s3.S3Client;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.*;
import zw.ac.uz.emhare.documentsreporting.document.RegistrationOperationalReportRenderer;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.GeneratedDocumentRepository;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;

/**
 * Preview stored output and derive alternate formats from the original immutable rows. @author
 * Tinashe K
 */
@RestController
@RequestMapping("/api/documents")
public class RegistrationReportFileController {
  private final GeneratedDocumentRepository documents;
  private final RegistrationOperationalReportRenderer renderer;
  private final EmhareCurrentUserResolver users;
  private final S3Client storage;

  public RegistrationReportFileController(
      GeneratedDocumentRepository documents,
      RegistrationOperationalReportRenderer renderer,
      EmhareCurrentUserResolver users,
      S3Client storage) {
    this.documents = documents;
    this.renderer = renderer;
    this.users = users;
    this.storage = storage;
  }

  @GetMapping("/{id}/registration-report/{extension:pdf|xlsx|csv}")
  @PreAuthorize("hasRole('system-admin') or hasAuthority('PERM_STUDENT_RECORDS_REPORT_READ')")
  @DeclaresPermissions(existingOnly = true, value = "STUDENT_RECORDS_REPORT_READ")
  public ResponseEntity<byte[]> file(
      @PathVariable UUID id, @PathVariable String extension, Authentication actor) {
    var owner = users.fromAuthentication(actor).orElseThrow().auditUserId();
    var document =
        documents
            .findByIdAndDeletedAtIsNull(id)
            .filter(
                d ->
                    d.getDocumentType() == GeneratedDocument.DocumentType.REGISTRATION_REPORT
                        && owner.equals(d.getOwnerUserId())
                        && d.getStatus() == GeneratedDocument.Status.STORED)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    var format =
        GeneratedDocument.RegistrationReportOutputFormat.valueOf(
            extension.toUpperCase(Locale.ROOT));
    byte[] result =
        format == document.getRegistrationReportOutputFormat()
            ? storage
                .getObjectAsBytes(
                    request ->
                        request.bucket(document.getStorageBucket()).key(document.getStorageKey()))
                .asByteArray()
            : renderer.render(document, format).content();
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .contentType(MediaType.parseMediaType(format.contentType()))
        .body(result);
  }
}
