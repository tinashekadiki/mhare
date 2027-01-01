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
import zw.ac.uz.emhare.common.support.SupportEvents;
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
  public Page<ReportRequestSummary> requests(
      UUID actor, int page, int size, Map<String, String> params) {
    return registerReader
        .read(
            RegistrationReportRequest.class,
            "from RegistrationReportRequest r where r.deletedAt is null and r.requestedByUserId ="
                + " :actor",
            Map.of("actor", actor),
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
    var request =
        requests.saveAndFlush(
            new RegistrationReportRequest(type, format, json(scope), actor, clock.instant()));
    SupportEvents.job("registration.snapshot", request.getId(), "QUEUED", null);
    return summary(request);
  }

  @Transactional(readOnly = true)
  public ReportRequestSummary job(UUID actor, UUID id) {
    return requests
        .findByIdAndRequestedByUserId(id, actor)
        .map(this::summary)
        .orElseThrow(
            () -> new IllegalArgumentException("Registration report request was not found."));
  }

  public record JobPage(List<ReportRequestSummary> items, long totalElements, long activeCount) {}

  @Transactional(readOnly = true)
  public JobPage jobs(UUID actor, int page, int size, String search) {
    var results = requests(actor, page, size, Map.of("search", search));
    return new JobPage(
        results.getContent(), results.getTotalElements(), requests.activeCount(actor));
  }

  @Transactional(timeout = 60)
  public void prepare(UUID id) {
    requests
        .lockPending(id)
        .ifPresent(
            request -> {
              ReportScope scope = objectMapper.readValue(request.getScopeJson(), ReportScope.class);
              ReportPage snapshot =
                  reports.query(request.getReportType(), scope, 0, MAXIMUM_EXPORT_ROWS);
              if (snapshot.totalElements() > MAXIMUM_EXPORT_ROWS) {
                request.fail(
                    "Export exceeds 10,000 rows. Narrow the academic period, programme, unit, or"
                        + " Module scope.",
                    clock.instant());
                return;
              }
              request.generating();
              outbox.enqueueRegistrationReportRequested(
                  request, snapshot.columns(), snapshot.rows());
            });
  }

  @Transactional
  public void preparationFailed(UUID id) {
    requests
        .lockPending(id)
        .ifPresent(
            request ->
                request.fail(
                    "The report could not be prepared. Check the scope and request a new export.",
                    clock.instant()));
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

  @org.springframework.beans.factory.annotation.Autowired
  private zw.ac.uz.emhare.studentrecords.integration.http.AcademicSetupRegistrationHttpService
      academic;

  private String json(ReportScope scope) {
    try {
      if (academic == null
          || !(org.springframework.security.core.context.SecurityContextHolder.getContext()
                  .getAuthentication()
              instanceof
              org.springframework.security.oauth2.server.resource.authentication
                          .JwtAuthenticationToken
                      jwt)) return objectMapper.writeValueAsString(scope);
      var auth = "Bearer " + jwt.getToken().getTokenValue();
      var labels = new java.util.HashMap<String, String>();
      var data = objectMapper.valueToTree(scope);
      for (var field :
          Map.of(
                  "academicPeriodId",
                  "academicPeriods",
                  "academicUnitId",
                  "academicUnits",
                  "programmeId",
                  "programmes",
                  "moduleId",
                  "modules")
              .entrySet()) {
        var value = data.path(field.getKey());
        if (!value.isString()) continue;
        var path = new java.util.ArrayList<String>();
        var visited = new java.util.HashSet<UUID>();
        for (UUID current = UUID.fromString(value.asString()); current != null; ) {
          if (!visited.add(current) || visited.size() > 30)
            throw new IllegalArgumentException("Invalid academic hierarchy.");
          var id = current;
          var option =
              academic.reportOptions(auth, field.getValue(), id).items().stream()
                  .filter(item -> id.equals(item.id()))
                  .findFirst()
                  .orElseThrow(() -> new IllegalArgumentException("Invalid report filter."));
          boolean unit = field.getKey().equals("academicUnitId");
          path.addFirst(
              unit
                  ? option.name()
                  : String.join(
                      " · ",
                      java.util.stream.Stream.of(option.code(), option.name())
                          .filter(java.util.Objects::nonNull)
                          .distinct()
                          .toList()));
          current = unit ? option.parentId() : null;
        }
        labels.put(field.getKey(), String.join(" > ", path));
      }
      ((tools.jackson.databind.node.ObjectNode) data)
          .set("labels", objectMapper.valueToTree(labels));
      return objectMapper.writeValueAsString(data);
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
