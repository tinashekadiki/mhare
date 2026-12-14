package zw.ac.uz.emhare.documentsreporting.api.controller;

import static zw.ac.uz.emhare.common.persistence.CompactRecord.field;

import jakarta.persistence.EntityManager;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.persistence.CompactRecord;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;
import zw.ac.uz.emhare.documentsreporting.upload.UploadedDocumentService;
import zw.ac.uz.emhare.documentsreporting.upload.domain.model.UploadedDocument;

/** Details and recorded revisions for the service's administrative registers. @author Tinashe K */
@RestController
@Transactional(readOnly = true)
@RequestMapping("/api/documents/compact-records")
public class CompactRegisterController {
  private static final Map<String, CompactRecord> RECORDS =
      Map.ofEntries(
          Map.entry(
              "official-documents",
              CompactRecord.of(
                  GeneratedDocument.class,
                  "Official document",
                  field("Document number", GeneratedDocument::getDocumentNumber),
                  field("Status", GeneratedDocument::getStatus),
                  field("Retry available", GeneratedDocument::canRetry),
                  field("Generated at", GeneratedDocument::getGeneratedAt),
                  field("Student number", GeneratedDocument::getStudentNumber),
                  field("Programme name", GeneratedDocument::getProgrammeName),
                  field("Programme code", GeneratedDocument::getProgrammeCode),
                  field("Document type", GeneratedDocument::getDocumentType),
                  field("Academic period code", GeneratedDocument::getAcademicPeriodCode),
                  field("Registration report type", GeneratedDocument::getRegistrationReportType),
                  field(
                      "Registration report output format",
                      GeneratedDocument::getRegistrationReportOutputFormat))),
          Map.entry(
              "uploaded-documents",
              CompactRecord.of(
                  UploadedDocument.class,
                  "Uploaded document",
                  field("Document type code", UploadedDocument::getDocumentTypeCode),
                  field("Owner type", UploadedDocument::getOwnerType),
                  field("Original file name", UploadedDocument::getOriginalFileName),
                  field("Mime type", UploadedDocument::getMimeType),
                  field("File size bytes", UploadedDocument::getFileSizeBytes),
                  field("Uploaded at", UploadedDocument::getUploadedAt),
                  field("Verification status", UploadedDocument::getVerificationStatus),
                  field("Verified at", UploadedDocument::getVerifiedAt))));

  private final EntityManager entityManager;

  private final UploadedDocumentService uploads;

  public CompactRegisterController(EntityManager entityManager, UploadedDocumentService uploads) {
    this.entityManager = entityManager;
    this.uploads = uploads;
  }

  @PreAuthorize("hasAnyAuthority('PERM_DOCUMENTS_OFFICIAL_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"DOCUMENTS_OFFICIAL_READ"})
  @GetMapping("/{kind:official-documents|uploaded-documents}/{id}")
  public CompactRecord.Result readOfficialDocuments(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    if ("uploaded-documents".equals(kind)) {
      uploads.document(id);
      var result = RECORDS.get(kind).read(entityManager, id, audit);
      return audit
          ? result
          : result.withActionFacts(
              Map.of("Review available", Boolean.toString(uploads.reviewAvailable(id))));
    }
    return RECORDS.get(kind).read(entityManager, id, audit);
  }
}
