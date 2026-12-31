package zw.ac.uz.emhare.documentsreporting.infrastructure.persistence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.documentsreporting.document.api.model.DocumentResponses.DocumentSummary;
import zw.ac.uz.emhare.documentsreporting.upload.UploadedDocumentService.EvidenceScope;
import zw.ac.uz.emhare.documentsreporting.upload.api.model.UploadedDocumentResponses.UploadedDocumentSummary;

/**
 * Bounded metadata projections. Never fetch report rows, OCR text, storage keys or file content.
 *
 * @author Tinashe K
 */
@Component
@Transactional(readOnly = true)
public class DocumentRegister {
  private final JdbcClient database;

  public DocumentRegister(JdbcClient database) {
    this.database = database;
  }

  public record Page<T>(List<T> items, long totalElements) {}

  public record Counts(Map<String, Long> statuses, long retryAvailable) {}

  private static final String EVIDENCE_SCOPE =
      """
      from uploaded_documents u
      where u.deleted_at is null
        and (? or u.uploaded_by_user_id=?)
        and (u.owner_type <> 'APPLICATION' or ? or u.uploaded_by_user_id=?)
        and (u.owner_type <> 'REFEREE_INVITATION' or ?)
      """;

  private static List<Object> access(EvidenceScope scope) {
    return List.of(
        scope.administrator(),
        scope.actorId(),
        scope.applications(),
        scope.actorId(),
        scope.references());
  }

  public Counts uploadCounts(EvidenceScope scope) {
    return counts(
        "select u.verification_status as status,count(*) as total,0 as retries "
            + EVIDENCE_SCOPE
            + " group by u.verification_status",
        access(scope));
  }

  public Counts officialCounts() {
    return counts(
        """
select status,count(*) as total,count(*) filter(where status='FAILED' and generation_attempt_count<10) as retries
from generated_documents where deleted_at is null group by status
""",
        List.of());
  }

  private Counts counts(String sql, List<Object> bindings) {
    var statuses = new HashMap<String, Long>();
    long retries = 0;
    for (var row : database.sql(sql).params(bindings).query().listOfRows()) {
      statuses.put((String) row.get("status"), ((Number) row.get("total")).longValue());
      retries += ((Number) row.get("retries")).longValue();
    }
    return new Counts(statuses, retries);
  }

  public Page<UploadedDocumentSummary> uploads(
      EvidenceScope scope, int page, int size, Map<String, String> parameters) {
    String source =
        """
select u.id as report_id, u.document_type_code c0,u.original_file_name c1,u.owner_type c2,
  u.owner_id c3,u.uploaded_at c4,u.file_size_bytes c5,u.verification_status c6,
  u.verified_at c7,u.uploaded_by_user_id c8,u.mime_type,u.checksum_sha256,u.verified_by_user_id,
  u.verification_comment,u.rejection_reason,u.replaces_document_id,u.version,
  (select o.status from document_ocr_extractions o where o.uploaded_document_id=u.id and o.deleted_at is null) as extraction_status
"""
            + EVIDENCE_SCOPE;
    var bindings = new ArrayList<>(access(scope));
    if (parameters.containsKey("ownerType")) {
      source += " and u.owner_type=? and u.owner_id=?";
      bindings.add(parameters.get("ownerType").trim().toUpperCase(java.util.Locale.ROOT));
      bindings.add(UUID.fromString(parameters.get("ownerId")));
    }
    if (parameters.containsKey("documentTypeCode")) {
      source += " and u.document_type_code=?";
      bindings.add(parameters.get("documentTypeCode"));
    }
    if (parameters.containsKey("replacesDocumentId")) {
      source += " and u.replaces_document_id=?";
      bindings.add(UUID.fromString(parameters.get("replacesDocumentId")));
    }
    if (Boolean.parseBoolean(parameters.get("excludeRejected")))
      source += " and u.verification_status<>'REJECTED'";
    String fields =
        """
report_id as id,c0 as document_type_code,c1 as original_file_name,c2 as owner_type,c3 as owner_id,
c4 as uploaded_at,c5 as file_size_bytes,c6 as verification_status,c7 as verified_at,c8 as uploaded_by_user_id,
mime_type,checksum_sha256,verified_by_user_id,verification_comment,rejection_reason,replaces_document_id,
version,extraction_status
""";
    return read(
        UploadedDocumentSummary.class,
        source,
        fields,
        List.of(
            "documentTypeCode",
            "originalFileName",
            "ownerType",
            "ownerId",
            "uploadedAt",
            "fileSizeBytes",
            "verificationStatus",
            "verifiedAt",
            "uploadedByUserId"),
        bindings,
        "c6",
        "uploadedAt",
        page,
        size,
        parameters);
  }

  public Page<DocumentSummary> official(int page, int size, Map<String, String> parameters) {
    String source =
        """
select g.id as report_id,g.document_number c0,
  case when g.document_type='APPLICATION_FEE_RECEIPT' then g.application_fee_receipt_snapshot->>'paymentReference'
       else coalesce(g.student_number,o.application_number) end c1,
  g.academic_period_code c2,
  case when g.document_type='APPLICATION_FEE_RECEIPT' then 'Application fee receipt'
       else coalesce(g.registration_report_type,p.decision_label,o.programme_name,g.programme_name) end c3,
  g.status c4,g.generated_at c5,g.size_bytes c6,g.generation_attempt_count c7,g.requested_at c8,g.document_type c9,
  coalesce(g.application_fee_receipt_snapshot->>'providerCode',g.registration_report_output_format,p.decision_code,o.offer_type,g.programme_code) as decision_code,
  g.template_code,g.template_version,g.checksum_sha256,g.page_count,g.last_failure_reason,g.version
from generated_documents g
left join progression_decision_projections p on p.id=g.progression_decision_projection_id and p.deleted_at is null
left join offer_letter_projections o on o.id=g.offer_letter_projection_id and o.deleted_at is null
where g.deleted_at is null
""";
    var bindings = new ArrayList<Object>();
    if (parameters.containsKey("academicPeriodId")) {
      source += " and g.academic_period_id=?";
      bindings.add(UUID.fromString(parameters.get("academicPeriodId")));
    }
    String fields =
        """
report_id as id,c0 as document_number,c1 as student_number,c2 as academic_period_code,c3 as decision_label,
c4 as status,c5 as generated_at,c6 as size_bytes,c7 as generation_attempt_count,c8 as requested_at,
c9 as document_type,decision_code,template_code,template_version,checksum_sha256,page_count,last_failure_reason,version,
(c4='FAILED' and c7<10) as retry_available
""";
    return read(
        DocumentSummary.class,
        source,
        fields,
        List.of(
            "documentNumber",
            "studentNumber",
            "academicPeriodCode",
            "decisionLabel",
            "status",
            "generatedAt",
            "sizeBytes",
            "generationAttemptCount",
            "requestedAt",
            "documentType"),
        bindings,
        "c4",
        "requestedAt",
        page,
        size,
        parameters);
  }

  private <T> Page<T> read(
      Class<T> type,
      String source,
      String fields,
      List<String> columns,
      List<Object> access,
      String statusColumn,
      String order,
      int page,
      int size,
      Map<String, String> parameters) {
    var pagination = RegisterQuery.page(page, size);
    var options = new HashMap<>(parameters);
    if (!options.containsKey("sort")) {
      options.put("sort", order);
      options.put("direction", "desc");
    }
    var query = RegisterQuery.sql(columns, options);
    String scope = " from (" + source + ") records where true" + query.where();
    var bindings = new ArrayList<>(access);
    bindings.addAll(query.values());
    if (parameters.containsKey("id")) {
      scope += " and report_id=?";
      bindings.add(UUID.fromString(parameters.get("id")));
    }
    if (parameters.containsKey("status")) {
      scope += " and " + statusColumn + "=?";
      bindings.add(parameters.get("status"));
    }
    long total =
        database.sql("select count(*)" + scope).params(bindings).query(Long.class).single();
    var rows =
        database
            .sql("select " + fields + scope + query.order() + " limit ? offset ?")
            .params(bindings)
            .param(size)
            .param(pagination.getOffset())
            .query(type)
            .list();
    return new Page<>(rows, total);
  }
}
