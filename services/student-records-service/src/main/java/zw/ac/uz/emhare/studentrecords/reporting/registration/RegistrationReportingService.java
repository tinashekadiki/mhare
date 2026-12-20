package zw.ac.uz.emhare.studentrecords.reporting.registration;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.studentrecords.integration.StudentRecordsIntegrationOutboxService;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportRequest;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportRequest.OutputFormat;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportType;
import zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence.RegistrationOperationalReportRepository;
import zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence.RegistrationOperationalReportRepository.ReportPage;
import zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence.RegistrationOperationalReportRepository.ReportScope;
import zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence.RegistrationReportRequestRepository;

/** Provides paginated registers and bounded asynchronous exports. @author Tinashe K */
@Service
public class RegistrationReportingService {
  private static final int MAXIMUM_EXPORT_ROWS = 10_000;
  private final RegistrationOperationalReportRepository reports;
  private final RegistrationReportRequestRepository requests;
  private final StudentRecordsIntegrationOutboxService outbox;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public RegistrationReportingService(
      RegistrationOperationalReportRepository reports,
      RegistrationReportRequestRepository requests,
      StudentRecordsIntegrationOutboxService outbox,
      ObjectMapper objectMapper,
      Clock clock) {
    this.reports = reports;
    this.requests = requests;
    this.outbox = outbox;
    this.objectMapper = objectMapper;
    this.clock = clock;
  }

  private RegisterReader registerReader;

  @org.springframework.beans.factory.annotation.Autowired
  void setRegisterReader(RegisterReader registerReader) {
    this.registerReader = registerReader;
  }

  @Transactional(readOnly = true)
  public ReportPage report(
      RegistrationReportType type,
      ReportScope scope,
      int page,
      int size,
      Map<String, String> parameters) {
    RegisterQuery.page(page, size);
    return reports.query(type, scope, page, size, parameters);
  }

  @Transactional(readOnly = true)
  public Page<ReportRequestSummary> requests(int page, int size, Map<String, String> params) {
    return registerReader
        .read(
            RegistrationReportRequest.class,
            "from RegistrationReportRequest r where r.deletedAt is null",
            Map.of(),
            Map.of(
                "status",
                List.of("r.status"),
                "requestedAt",
                List.of("r.requestedAt"),
                "reportType",
                List.of("r.reportType"),
                "outputFormat",
                List.of("r.outputFormat")),
            "r.requestedAt desc",
            params,
            RegisterQuery.page(page, size))
        .map(this::summary);
  }

  @Transactional
  public ReportRequestSummary requestExport(
      RegistrationReportType type, OutputFormat format, ReportScope scope, UUID actor) {
    ReportPage snapshot = reports.query(type, scope, 0, MAXIMUM_EXPORT_ROWS);
    if (snapshot.totalElements() > MAXIMUM_EXPORT_ROWS) {
      throw new IllegalStateException(
          "Export exceeds 10,000 rows. Narrow the academic period, programme, unit, or Module"
              + " scope.");
    }
    RegistrationReportRequest request =
        requests.saveAndFlush(
            new RegistrationReportRequest(type, format, json(scope), actor, clock.instant()));
    outbox.enqueueRegistrationReportRequested(request, snapshot.columns(), snapshot.rows());
    return summary(request);
  }

  @Transactional
  public void complete(UUID requestId, UUID generatedDocumentId, boolean stored, String reason) {
    RegistrationReportRequest request =
        requests
            .findById(requestId)
            .orElseThrow(
                () -> new IllegalArgumentException("Registration report request was not found."));
    if (stored) request.complete(generatedDocumentId, clock.instant());
    else request.fail(reason, clock.instant());
  }

  private String json(ReportScope scope) {
    try {
      return objectMapper.writeValueAsString(scope);
    } catch (JacksonException exception) {
      throw new IllegalArgumentException("Registration report scope is invalid.", exception);
    }
  }

  private ReportRequestSummary summary(RegistrationReportRequest request) {
    return new ReportRequestSummary(
        request.getId(),
        request.getReportType(),
        request.getOutputFormat(),
        request.getScopeJson(),
        request.getStatus(),
        request.getRequestedByUserId(),
        request.getRequestedAt(),
        request.getGeneratedDocumentId(),
        request.getCompletedAt(),
        request.getFailureReason(),
        request.getVersion());
  }

  public record ReportRequestSummary(
      UUID id,
      RegistrationReportType reportType,
      OutputFormat outputFormat,
      String scopeJson,
      RegistrationReportRequest.Status status,
      UUID requestedByUserId,
      java.time.Instant requestedAt,
      UUID generatedDocumentId,
      java.time.Instant completedAt,
      String failureReason,
      long version) {}
}
