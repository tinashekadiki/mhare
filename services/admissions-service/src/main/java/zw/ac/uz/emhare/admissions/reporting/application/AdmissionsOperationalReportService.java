package zw.ac.uz.emhare.admissions.reporting.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.admissions.integration.StudentRecordsReportingClient;
import zw.ac.uz.emhare.admissions.integration.StudentRecordsReportingClient.RegistrationOutcomeResult;
import zw.ac.uz.emhare.admissions.integration.http.StudentRecordsReportingHttpService.RegistrationOutcome;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsOperationalReport.ChartPoint;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsOperationalReport.Column;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsOperationalReport.Metric;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsIntakeMovementRow;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsOperationalReportRepository;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsOperationalReportRow;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsPaymentReceivedRow;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsReportSnapshots;

/** Builds every approved Admissions family from canonical workflow evidence. @author Tinashe K */
@Service
public class AdmissionsOperationalReportService {

  private static final Set<String> ACCEPTED_STATUSES = Set.of("ACCEPTED", "CONVERTED");

  private final AdmissionsOperationalReportRepository repository;
  private final AdmissionsReportCatalogueService catalogueService;
  private final StudentRecordsReportingClient studentRecordsClient;
  private final Clock clock;

  public AdmissionsOperationalReportService(
      AdmissionsOperationalReportRepository repository,
      AdmissionsReportCatalogueService catalogueService,
      StudentRecordsReportingClient studentRecordsClient,
      Clock clock) {
    this.repository = repository;
    this.catalogueService = catalogueService;
    this.studentRecordsClient = studentRecordsClient;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public AdmissionsOperationalReport generate(
      AdmissionsReportCode code, AdmissionsPipelineReportQuery query) {
    AdmissionsReportDefinition definition = catalogueService.require(code);
    Instant generatedAt = clock.instant();
    if (code == AdmissionsReportCode.INTAKE_MOVEMENTS) {
      return intakeMovements(definition, generatedAt, repository.findIntakeMovements(query));
    }
    if (code == AdmissionsReportCode.PAYMENTS_RECEIVED) {
      return payments(definition, generatedAt, repository.findPayments(query));
    }
    List<AdmissionsOperationalReportRow> rows = repository.findRows(query);
    return batch(code, definition, generatedAt, rows);
  }

  private AdmissionsOperationalReport batch(
      AdmissionsReportCode code,
      AdmissionsReportDefinition definition,
      Instant generatedAt,
      List<AdmissionsOperationalReportRow> rows) {
    return switch (code) {
      case APPLICATION_DEMAND -> demand(definition, generatedAt, rows);
      case EXECUTIVE_STATISTICS -> executive(definition, generatedAt, rows);
      case APPLICANT_REGISTERS -> registers(definition, generatedAt, rows);
      case SPECIAL_CATEGORY_REGISTERS -> specialCategories(definition, generatedAt, rows);
      case SELECTION_SCHEDULES -> selectionSchedules(definition, generatedAt, rows);
      case ADMISSIONS_ANALYSIS -> analysis(definition, generatedAt, rows);
      case OFFER_LETTERS -> offerLetters(definition, generatedAt, rows);
      case INTAKE_MOVEMENTS, PAYMENTS_RECEIVED ->
          throw new IllegalStateException(code + " is prepared separately.");
    };
  }

  /**
   * Flush complete applicants together. Distinct applications and applicants then add across
   * batches.
   */
  @Transactional(timeout = 480)
  public void prepare(
      AdmissionsReportCode code,
      AdmissionsPipelineReportQuery query,
      AdmissionsReportSnapshots snapshots,
      UUID id) {
    var definition = catalogueService.require(code);
    var timestamp = clock.instant();
    if (code == AdmissionsReportCode.INTAKE_MOVEMENTS) {
      var rows = new ArrayList<AdmissionsIntakeMovementRow>();
      repository.findIntakeMovements(
          query,
          row -> {
            rows.add(row);
            if (rows.size() >= 100) {
              snapshots.add(id, code, intakeMovements(definition, timestamp, rows).rows());
              rows.clear();
            }
          },
          0);
      snapshots.add(id, code, intakeMovements(definition, timestamp, rows).rows());
      snapshots.complete(id, intakeMovements(definition, timestamp, List.of()), 0, 0, false);
      return;
    }
    if (code == AdmissionsReportCode.PAYMENTS_RECEIVED) {
      var rows = new ArrayList<AdmissionsPaymentReceivedRow>();
      var applications = new HashSet<UUID>();
      repository.findPayments(
          query,
          row -> {
            applications.add(row.applicationId());
            rows.add(row);
            if (rows.size() >= 100) {
              snapshots.add(id, code, payments(definition, timestamp, rows).rows());
              rows.clear();
            }
          },
          0);
      snapshots.add(id, code, payments(definition, timestamp, rows).rows());
      snapshots.complete(
          id, payments(definition, timestamp, List.of()), applications.size(), 0, false);
      return;
    }
    class Batches {
      final ArrayList<AdmissionsOperationalReportRow> rows = new ArrayList<>();
      final Set<UUID> applications = new HashSet<>();
      final Set<UUID> firstChoices = new HashSet<>();
      long applicationCount, applicantCount;
      boolean unavailable;

      void accept(AdmissionsOperationalReportRow row) {
        boolean newPerson =
            rows.isEmpty() || !rows.getLast().applicantId().equals(row.applicantId());
        if (newPerson && (rows.size() >= 75 || applications.size() >= 75)) flush();
        if (firstChoice(row) && firstChoices.add(row.choiceId())) applicantCount++;
        if (applications.add(row.applicationId())) applicationCount++;
        if (applications.size() > 100 || rows.size() > 1000)
          throw new IllegalArgumentException(
              "Narrow the report intake to reduce a single applicant's history.");
        rows.add(row);
      }

      void flush() {
        if (rows.isEmpty()) return;
        var partial = batch(code, definition, timestamp, rows);
        unavailable |=
            code == AdmissionsReportCode.EXECUTIVE_STATISTICS && partial.notes().size() > 1;
        snapshots.add(id, code, partial.rows());
        rows.clear();
        applications.clear();
        firstChoices.clear();
      }
    }
    var batches = new Batches();
    boolean selection = code == AdmissionsReportCode.SELECTION_SCHEDULES;
    repository.findRows(
        query,
        batches::accept,
        0,
        selection,
        selection || code == AdmissionsReportCode.ADMISSIONS_ANALYSIS);
    batches.flush();
    snapshots.complete(
        id,
        batch(code, definition, timestamp, List.of()),
        batches.applicationCount,
        batches.applicantCount,
        batches.unavailable);
  }

  private AdmissionsOperationalReport demand(
      AdmissionsReportDefinition definition,
      Instant generatedAt,
      List<AdmissionsOperationalReportRow> evidence) {
    Map<String, DemandAggregate> programmes = new LinkedHashMap<>();
    for (AdmissionsOperationalReportRow row : evidence) {
      if (row.choiceId() == null) continue;
      String key = text(row.programmeCode(), row.programmeId());
      programmes.computeIfAbsent(key, ignored -> new DemandAggregate(row)).add(row);
    }
    List<List<String>> rows =
        programmes.values().stream()
            .sorted(
                Comparator.comparing(value -> value.programmeCode, String.CASE_INSENSITIVE_ORDER))
            .map(DemandAggregate::row)
            .toList();
    List<ChartPoint> chart =
        programmes.values().stream()
            .sorted(Comparator.comparingLong(DemandAggregate::choiceCount).reversed())
            .limit(20)
            .map(
                value ->
                    new ChartPoint(value.programmeCode, value.choiceCount(), "Programme choices"))
            .toList();
    return report(
        definition,
        generatedAt,
        evidence,
        rows,
        chart,
        columns(
            "programme",
            "Programme",
            "academicUnit",
            "Academic unit",
            "applications",
            "Applications",
            "applicants",
            "Applicants",
            "choices",
            "Choices",
            "first",
            "1st choice",
            "second",
            "2nd choice",
            "third",
            "3rd choice",
            "female",
            "Female",
            "male",
            "Male",
            "otherGender",
            "Other/not recorded",
            "offered",
            "Offered",
            "accepted",
            "Accepted",
            "pending",
            "Pending approval"),
        List.of(
            "Applicants are counted by 1st choice only, so each applicant is counted once, under"
                + " their 1st-choice Programme. Applications and choice counts include every ranked"
                + " Programme choice."));
  }

  private AdmissionsOperationalReport executive(
      AdmissionsReportDefinition definition,
      Instant generatedAt,
      List<AdmissionsOperationalReportRow> evidence) {
    List<UUID> ids =
        evidence.stream().map(AdmissionsOperationalReportRow::applicationId).distinct().toList();
    RegistrationOutcomeResult registrationResult =
        ids.isEmpty()
            ? new RegistrationOutcomeResult(true, List.of(), null)
            : studentRecordsClient.outcomes(ids);
    Set<UUID> confirmedApplications =
        registrationResult.outcomes().stream()
            .filter(outcome -> "CONFIRMED".equals(outcome.registrationStatus()))
            .map(RegistrationOutcome::sourceApplicationId)
            .collect(java.util.stream.Collectors.toSet());
    List<List<String>> rows = new ArrayList<>();
    appendExecutive(
        rows,
        "Intake",
        evidence,
        row -> text(row.intakeCode(), row.intakeId()),
        confirmedApplications);
    appendExecutive(
        rows,
        "Academic unit",
        evidence,
        row -> display(row.owningAcademicUnitName()),
        confirmedApplications);
    appendExecutive(
        rows,
        "Programme",
        evidence,
        row -> text(row.programmeCode(), row.programmeId()),
        confirmedApplications);
    appendExecutive(
        rows,
        "Submitted year",
        evidence,
        row ->
            row.submittedAt() == null
                ? "Not submitted"
                : String.valueOf(row.submittedAt().atZone(ZoneId.of("Africa/Harare")).getYear()),
        confirmedApplications);
    List<String> notes = new ArrayList<>();
    notes.add(
        "Accepted totals come from current accepted or converted applications; registered totals"
            + " require a confirmed Student Records registration session.");
    if (!registrationResult.available()) notes.add(registrationResult.unavailableReason());
    return report(
        definition,
        generatedAt,
        evidence,
        rows,
        rows.stream()
            .filter(row -> "Programme".equals(row.get(0)))
            .map(row -> new ChartPoint(row.get(1), parse(row.get(5)), "Accepted"))
            .toList(),
        columns(
            "scope",
            "Scope",
            "value",
            "Value",
            "applications",
            "Applications",
            "applicants",
            "Applicants",
            "offered",
            "Offered",
            "accepted",
            "Accepted",
            "converted",
            "Converted",
            "registered",
            "Registered"),
        notes);
  }

  private static void appendExecutive(
      List<List<String>> destination,
      String scope,
      List<AdmissionsOperationalReportRow> evidence,
      Function<AdmissionsOperationalReportRow, String> dimension,
      Set<UUID> confirmedApplications) {
    Map<String, ExecutiveAggregate> groups = new LinkedHashMap<>();
    evidence.forEach(
        row ->
            groups
                .computeIfAbsent(dimension.apply(row), ignored -> new ExecutiveAggregate())
                .add(row));
    groups.entrySet().stream()
        .sorted(Map.Entry.comparingByKey(String.CASE_INSENSITIVE_ORDER))
        .forEach(
            entry -> {
              ExecutiveAggregate value = entry.getValue();
              long registered =
                  value.applicationIds.stream().filter(confirmedApplications::contains).count();
              destination.add(
                  List.of(
                      scope,
                      entry.getKey(),
                      number(value.applicationIds.size()),
                      number(value.applicantIds.size()),
                      number(value.offered.size()),
                      number(value.accepted.size()),
                      number(value.converted.size()),
                      number(registered)));
            });
  }

  private AdmissionsOperationalReport registers(
      AdmissionsReportDefinition definition,
      Instant generatedAt,
      List<AdmissionsOperationalReportRow> evidence) {
    var rows =
        applications(evidence).values().stream()
            .map(
                choices -> {
                  var application = choices.getFirst();
                  return List.of(
                      application.applicationNumber(),
                      application.applicantName(),
                      display(application.intakeCode()),
                      display(application.applicationTypeCode()),
                      application.applicationStatus(),
                      programmeSummary(choices),
                      instant(application.submittedAt()));
                })
            .sorted(
                Comparator.comparing((List<String> row) -> row.get(1))
                    .thenComparing(List::getFirst))
            .toList();
    return report(
        definition,
        generatedAt,
        evidence,
        rows,
        List.of(),
        columns(
            "applicationNumber", "Application",
            "applicant", "Applicant",
            "intake", "Intake",
            "route", "Route",
            "status", "Current status",
            "programmes", "Programme choices",
            "submittedAt", "Submitted at"),
        List.of());
  }

  private AdmissionsOperationalReport specialCategories(
      AdmissionsReportDefinition definition,
      Instant generatedAt,
      List<AdmissionsOperationalReportRow> evidence) {
    List<List<String>> rows = new ArrayList<>();
    applications(evidence)
        .values()
        .forEach(
            applicationRows -> {
              AdmissionsOperationalReportRow application = applicationRows.getFirst();
              boolean disabled = hasDisability(application.disabilityStatusCode());
              boolean staffDependant = Boolean.TRUE.equals(application.staffDependant());
              boolean accepted = ACCEPTED_STATUSES.contains(application.applicationStatus());
              List<String> categories = new ArrayList<>();
              if (disabled) categories.add("Applicants with disabilities");
              if (staffDependant) categories.add("Staff dependants");
              if (disabled)
                categories.add(
                    accepted ? "Disabled applicants accepted" : "Disabled applicants not accepted");
              categories.forEach(
                  category ->
                      rows.add(
                          List.of(
                              category,
                              application.applicationNumber(),
                              application.applicantName(),
                              display(application.disabilityStatusCode()),
                              display(application.sponsorTypeCode()),
                              application.applicationStatus(),
                              programmeSummary(applicationRows))));
            });
    return report(
        definition,
        generatedAt,
        evidence,
        rows,
        List.of(),
        columns(
            "category",
            "Register",
            "applicationNumber",
            "Application",
            "applicant",
            "Applicant",
            "disability",
            "Disability",
            "sponsor",
            "Sponsor type",
            "status",
            "Current status",
            "programmes",
            "Programme choices"),
        List.of(
            "Special categories use the applicant profile snapshot; blank and explicit"
                + " no-disability values are excluded."));
  }

  private AdmissionsOperationalReport selectionSchedules(
      AdmissionsReportDefinition definition,
      Instant generatedAt,
      List<AdmissionsOperationalReportRow> evidence) {
    List<List<String>> rows = new ArrayList<>();
    evidence.stream()
        .filter(AdmissionsOperationalReportService::selectedChoice)
        .forEach(
            row -> {
              List<String> schedules = new ArrayList<>();
              if (contains(row.applicationTypeCode(), "POST")
                  || contains(row.applicationTypeCode(), "MBA")) {
                schedules.add("Postgraduate SAR");
              } else {
                schedules.add("Undergraduate SAR");
                schedules.add("Undergraduate rolling admissions");
              }
              schedules.add("Trimmed Programme list");
              if (contains(row.applicationTypeCode(), "EDUCATION"))
                schedules.add("Selected-applicant education report");
              schedules.forEach(
                  schedule ->
                      rows.add(
                          List.of(
                              schedule,
                              row.applicationNumber(),
                              row.applicantName(),
                              display(row.intakeCode()),
                              text(row.programmeCode(), row.programmeId()),
                              display(row.owningAcademicUnitName()),
                              number(row.choiceRank()),
                              decimal(row.totalPoints()),
                              display(row.decision()),
                              display(row.offerStatus()),
                              display(row.qualificationSummary()),
                              display(String.join(" | ", row.schoolsAttended())),
                              decimal(row.programmeWeightedScore()),
                              display(row.weightedSubjects()))));
            });
    return report(
        definition,
        generatedAt,
        evidence,
        rows,
        List.of(),
        columns(
            "schedule",
            "Schedule",
            "applicationNumber",
            "Application",
            "applicant",
            "Applicant",
            "intake",
            "Intake",
            "programme",
            "Programme",
            "academicUnit",
            "Academic unit",
            "rank",
            "Choice rank",
            "points",
            "Points",
            "decision",
            "Decision",
            "offerStatus",
            "Offer status",
            "qualifications",
            "Qualification evidence",
            "schools",
            "Schools/institutions",
            "programmeWeightedScore",
            "Programme weighted score",
            "weightedSubjects",
            "Subject points × reporting weight"),
        List.of(
            "New eMhare uses rolling per-applicant decisions; the undergraduate rolling schedule"
                + " replaces the legacy supplementary batch lifecycle."));
  }

  private AdmissionsOperationalReport intakeMovements(
      AdmissionsReportDefinition definition,
      Instant generatedAt,
      List<AdmissionsIntakeMovementRow> evidence) {
    List<List<String>> rows =
        evidence.stream()
            .map(
                row ->
                    List.of(
                        ACCEPTED_STATUSES.contains(row.applicationStatus())
                            ? "Accepted applicants moved"
                            : "Undecided applicants moved",
                        row.applicationNumber(),
                        row.applicantName(),
                        row.applicationStatus(),
                        display(row.previousIntakeCode()),
                        display(row.newIntakeCode()),
                        instant(row.changedAt()),
                        display(row.changedByUserId()),
                        display(row.reason())))
            .toList();
    return new AdmissionsOperationalReport(
        definition,
        generatedAt,
        List.of(new Metric("Movements", number(rows.size()))),
        columns(
            "movement",
            "Movement",
            "applicationNumber",
            "Application",
            "applicant",
            "Applicant",
            "status",
            "Current status",
            "fromIntake",
            "From intake",
            "toIntake",
            "To intake",
            "changedAt",
            "Changed at",
            "changedBy",
            "Changed by",
            "reason",
            "Audit reason"),
        rows,
        List.of(),
        List.of("Movement rows are reconstructed from Envers before-and-after intake snapshots."));
  }

  static final String PAYMENT_NOTE =
      "Only payments Finance has confirmed as paid are listed; paid dates use Harare time."
          + " Academic unit and Programme show the applicant's 1st choice.";

  private AdmissionsOperationalReport payments(
      AdmissionsReportDefinition definition,
      Instant generatedAt,
      List<AdmissionsPaymentReceivedRow> evidence) {
    var paidAt =
        java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.of("Africa/Harare"));
    List<List<String>> rows =
        evidence.stream()
            .map(
                row ->
                    List.of(
                        paidAt.format(row.paidAt()),
                        display(row.paymentReference()),
                        display(row.applicationNumber()),
                        display(row.applicantName()),
                        display(row.intakeCode()),
                        display(row.applicationTypeCode()),
                        display(row.applicantCategoryCode()),
                        row.programmeCode() == null
                            ? display(null)
                            : row.programmeCode() + " · " + display(row.programmeName()),
                        display(row.academicUnitName()),
                        money(row.amount()),
                        display(row.currencyCode()),
                        row.baseAmount() == null ? "" : money(row.baseAmount())))
            .toList();
    return new AdmissionsOperationalReport(
        definition,
        generatedAt,
        paymentMetrics(evidence),
        columns(
            "paidOn",
            "Paid on",
            "paymentReference",
            "Payment reference",
            "applicationNumber",
            "Application",
            "applicant",
            "Applicant",
            "intake",
            "Intake",
            "route",
            "Route",
            "category",
            "Category",
            "programme",
            "1st-choice Programme",
            "academicUnit",
            "Academic unit",
            "amount",
            "Amount",
            "currency",
            "Currency",
            "baseAmount",
            "Amount (base currency)"),
        rows,
        List.of(),
        List.of(PAYMENT_NOTE));
  }

  private static List<Metric> paymentMetrics(List<AdmissionsPaymentReceivedRow> evidence) {
    var byCurrency = new java.util.TreeMap<String, BigDecimal>();
    var base = new java.util.TreeMap<String, BigDecimal>();
    for (var row : evidence) {
      byCurrency.merge(display(row.currencyCode()), row.amount(), BigDecimal::add);
      if (row.baseAmount() != null)
        base.merge(display(row.baseCurrencyCode()), row.baseAmount(), BigDecimal::add);
    }
    return List.of(
        new Metric("Payments", number(evidence.size())),
        new Metric(
            "Applications",
            number(
                evidence.stream()
                    .map(AdmissionsPaymentReceivedRow::applicationId)
                    .distinct()
                    .count())),
        new Metric("Total received", totals(byCurrency)),
        new Metric("Total (base currency)", totals(base)));
  }

  /** Currency totals such as {@code "USD 1,250.00 · ZWG 300.00"}. */
  static String totals(Map<String, BigDecimal> totals) {
    if (totals.isEmpty()) return "0.00";
    return totals.entrySet().stream()
        .map(entry -> entry.getKey() + " " + String.format(Locale.ROOT, "%,.2f", entry.getValue()))
        .collect(java.util.stream.Collectors.joining(" · "));
  }

  private static String money(BigDecimal value) {
    return value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
  }

  private AdmissionsOperationalReport analysis(
      AdmissionsReportDefinition definition,
      Instant generatedAt,
      List<AdmissionsOperationalReportRow> evidence) {
    List<List<String>> rows = new ArrayList<>();
    appendAnalysis(rows, "Academic unit", evidence, row -> display(row.owningAcademicUnitName()));
    appendAnalysis(
        rows, "Programme", evidence, row -> text(row.programmeCode(), row.programmeId()));
    appendAnalysis(rows, "Intake", evidence, row -> text(row.intakeCode(), row.intakeId()));
    appendAnalysis(rows, "Gender", evidence, row -> display(row.genderCode()));
    appendAnalysis(
        rows,
        "Choice rank",
        evidence,
        row -> row.choiceRank() == null ? "No choice" : ordinal(row.choiceRank()));
    appendAnalysisValues(
        rows,
        "School/institution",
        evidence,
        row -> row.schoolsAttended().isEmpty() ? List.of(display(null)) : row.schoolsAttended());
    List<ChartPoint> chart =
        rows.stream()
            .filter(row -> "Programme".equals(row.get(0)))
            .sorted(Comparator.comparingLong((List<String> row) -> parse(row.get(4))).reversed())
            .limit(20)
            .map(row -> new ChartPoint(row.get(1), parse(row.get(4)), "Choices"))
            .toList();
    return report(
        definition,
        generatedAt,
        evidence,
        rows,
        chart,
        columns(
            "dimension",
            "Dimension",
            "value",
            "Value",
            "applications",
            "Applications",
            "applicants",
            "Applicants",
            "choices",
            "Choices",
            "accepted",
            "Accepted"),
        List.of(
            "Each row states its dimension. Applicants are counted by 1st choice only;"
                + " application totals are distinct and choice totals count ranked choice records."));
  }

  private static void appendAnalysis(
      List<List<String>> destination,
      String dimensionName,
      List<AdmissionsOperationalReportRow> evidence,
      Function<AdmissionsOperationalReportRow, String> dimension) {
    appendAnalysisValues(
        destination, dimensionName, evidence, row -> List.of(dimension.apply(row)));
  }

  private static void appendAnalysisValues(
      List<List<String>> destination,
      String dimensionName,
      List<AdmissionsOperationalReportRow> evidence,
      Function<AdmissionsOperationalReportRow, List<String>> dimensions) {
    Map<String, ExecutiveAggregate> groups = new LinkedHashMap<>();
    for (var row : evidence) {
      for (var value : dimensions.apply(row)) {
        groups.computeIfAbsent(value, ignored -> new ExecutiveAggregate()).add(row);
      }
    }
    groups.entrySet().stream()
        .sorted(Map.Entry.comparingByKey(String.CASE_INSENSITIVE_ORDER))
        .forEach(
            entry -> {
              ExecutiveAggregate value = entry.getValue();
              destination.add(
                  List.of(
                      dimensionName,
                      entry.getKey(),
                      number(value.applicationIds.size()),
                      number(value.applicantIds.size()),
                      number(value.choiceIds.size()),
                      number(value.accepted.size())));
            });
  }

  private AdmissionsOperationalReport offerLetters(
      AdmissionsReportDefinition definition,
      Instant generatedAt,
      List<AdmissionsOperationalReportRow> evidence) {
    List<List<String>> rows =
        evidence.stream()
            .filter(row -> row.offerId() != null)
            .map(
                row ->
                    List.of(
                        offerCategory(row),
                        row.offerNumber(),
                        row.applicationNumber(),
                        row.applicantName(),
                        text(row.programmeCode(), row.programmeId()),
                        display(row.offerType()),
                        display(row.offerStatus()),
                        row.publishedAt() == null ? "Not published" : "Published",
                        display(row.emailDeliveryStatus()),
                        display(row.offerResponse())))
            .toList();
    return report(
        definition,
        generatedAt,
        evidence,
        rows,
        List.of(),
        columns(
            "category",
            "Letter category",
            "offerNumber",
            "Offer",
            "applicationNumber",
            "Application",
            "applicant",
            "Applicant",
            "programme",
            "Programme",
            "offerType",
            "Offer type",
            "offerStatus",
            "Offer status",
            "publication",
            "Publication",
            "emailStatus",
            "Email status",
            "response",
            "Response"),
        List.of(
            "This register is read-only. PDF generation, current publication, bulk print and email"
                + " remain governed actions in the offer-letter workspace."));
  }

  private AdmissionsOperationalReport report(
      AdmissionsReportDefinition definition,
      Instant generatedAt,
      List<AdmissionsOperationalReportRow> evidence,
      List<List<String>> rows,
      List<ChartPoint> chart,
      List<Column> columns,
      List<String> notes) {
    Set<UUID> applications = new HashSet<>();
    Set<UUID> applicants = new HashSet<>();
    evidence.forEach(
        row -> {
          applications.add(row.applicationId());
          if (firstChoice(row)) applicants.add(row.choiceId());
        });
    return new AdmissionsOperationalReport(
        definition,
        generatedAt,
        List.of(
            new Metric("Applications", number(applications.size())),
            new Metric("Applicants", number(applicants.size())),
            new Metric("Report rows", number(rows.size()))),
        columns,
        rows,
        chart,
        notes);
  }

  private static Map<UUID, List<AdmissionsOperationalReportRow>> applications(
      List<AdmissionsOperationalReportRow> rows) {
    Map<UUID, List<AdmissionsOperationalReportRow>> applications = new LinkedHashMap<>();
    rows.forEach(
        row ->
            applications
                .computeIfAbsent(row.applicationId(), ignored -> new ArrayList<>())
                .add(row));
    return applications;
  }

  private static String programmeSummary(List<AdmissionsOperationalReportRow> rows) {
    return rows.stream()
        .filter(row -> row.choiceId() != null)
        .sorted(
            Comparator.comparing(
                row -> row.choiceRank() == null ? Integer.MAX_VALUE : row.choiceRank()))
        .map(row -> number(row.choiceRank()) + ". " + text(row.programmeCode(), row.programmeId()))
        .distinct()
        .collect(java.util.stream.Collectors.joining(" | "));
  }

  private static boolean selectedChoice(AdmissionsOperationalReportRow row) {
    return "ADMIT".equals(row.decision())
        || row.choiceStatus() != null
            && Set.of("ADMITTED", "OFFERED", "CONVERTED").contains(row.choiceStatus());
  }

  private static String offerCategory(AdmissionsOperationalReportRow row) {
    String domicile =
        "INTERNATIONAL".equals(row.applicantCategoryCode()) ? "International" : "Local";
    if (contains(row.applicationTypeCode(), "TRANSFER")) return domicile + " transfer";
    if (contains(row.applicationTypeCode(), "POST") || contains(row.applicationTypeCode(), "MBA")) {
      return domicile + " postgraduate";
    }
    return domicile + " undergraduate";
  }

  private static boolean hasDisability(String value) {
    if (value == null || value.isBlank()) return false;
    String normalized = value.trim().toUpperCase(Locale.ROOT);
    return !Set.of("NO", "NONE", "NOT_DISABLED", "NO_DISABILITY").contains(normalized);
  }

  private static boolean contains(String value, String fragment) {
    return value != null && value.toUpperCase(Locale.ROOT).contains(fragment);
  }

  private static List<Column> columns(String... keyLabels) {
    List<Column> columns = new ArrayList<>();
    for (int index = 0; index < keyLabels.length; index += 2) {
      columns.add(new Column(keyLabels[index], keyLabels[index + 1]));
    }
    return List.copyOf(columns);
  }

  private static String text(String value, UUID fallback) {
    return value == null || value.isBlank() ? display(fallback) : value;
  }

  private static String display(Object value) {
    return value == null || value.toString().isBlank() ? "Not recorded" : value.toString();
  }

  private static String instant(Instant value) {
    return value == null ? "Not recorded" : value.toString();
  }

  private static String decimal(BigDecimal value) {
    return value == null ? "Not recorded" : value.stripTrailingZeros().toPlainString();
  }

  private static String number(Number value) {
    return value == null ? "0" : String.valueOf(value);
  }

  private static long parse(String value) {
    return Long.parseLong(value);
  }

  private static String ordinal(int value) {
    if (value % 100 >= 11 && value % 100 <= 13) return value + "th";
    return value
        + switch (value % 10) {
          case 1 -> "st";
          case 2 -> "nd";
          case 3 -> "rd";
          default -> "th";
        };
  }

  /** ADR-0037: an applicant is counted once, by their 1st choice. */
  static boolean firstChoice(AdmissionsOperationalReportRow row) {
    return row.choiceId() != null && row.choiceRank() != null && row.choiceRank() == 1;
  }

  private static final class ExecutiveAggregate {
    private final Set<UUID> applicationIds = new HashSet<>();
    private final Set<UUID> applicantIds = new HashSet<>();
    private final Set<UUID> choiceIds = new HashSet<>();
    private final Set<UUID> offered = new HashSet<>();
    private final Set<UUID> accepted = new HashSet<>();
    private final Set<UUID> converted = new HashSet<>();

    private void add(AdmissionsOperationalReportRow row) {
      applicationIds.add(row.applicationId());
      if (firstChoice(row)) applicantIds.add(row.choiceId());
      if (row.choiceId() != null) choiceIds.add(row.choiceId());
      if (row.offerId() != null
          && !"DRAFT".equals(row.offerStatus())
          && !"WITHDRAWN".equals(row.offerStatus())) offered.add(row.applicationId());
      if (ACCEPTED_STATUSES.contains(row.applicationStatus())) accepted.add(row.applicationId());
      if ("CONVERTED".equals(row.applicationStatus())) converted.add(row.applicationId());
    }
  }

  private static final class DemandAggregate {
    private final String programmeCode;
    private final String programmeName;
    private final String academicUnit;
    private final Set<UUID> applicationIds = new HashSet<>();
    private final Set<UUID> applicantIds = new HashSet<>();
    private final Set<UUID> choiceIds = new HashSet<>();
    private final Map<Integer, Set<UUID>> ranks = new HashMap<>();
    private final Map<String, Set<UUID>> genders = new HashMap<>();
    private final Set<UUID> offered = new HashSet<>();
    private final Set<UUID> accepted = new HashSet<>();
    private final Set<UUID> pending = new HashSet<>();

    private DemandAggregate(AdmissionsOperationalReportRow row) {
      programmeCode = text(row.programmeCode(), row.programmeId());
      programmeName = display(row.programmeName());
      academicUnit = display(row.owningAcademicUnitName());
    }

    private void add(AdmissionsOperationalReportRow row) {
      applicationIds.add(row.applicationId());
      choiceIds.add(row.choiceId());
      if (row.choiceRank() != null)
        ranks.computeIfAbsent(row.choiceRank(), ignored -> new HashSet<>()).add(row.choiceId());
      if (firstChoice(row)) {
        applicantIds.add(row.choiceId());
        genders
            .computeIfAbsent(display(row.genderCode()), ignored -> new HashSet<>())
            .add(row.choiceId());
      }
      if (row.offerId() != null && !Set.of("DRAFT", "WITHDRAWN").contains(row.offerStatus()))
        offered.add(row.applicationId());
      if (ACCEPTED_STATUSES.contains(row.applicationStatus())) accepted.add(row.applicationId());
      if (row.decision() == null
          && row.choiceStatus() != null
          && Set.of(
                  "ELIGIBLE", "CONDITIONALLY_ELIGIBLE", "REQUIRES_REVIEW", "UNDER_ACADEMIC_REVIEW")
              .contains(row.choiceStatus())) pending.add(row.applicationId());
    }

    private long choiceCount() {
      return choiceIds.size();
    }

    private List<String> row() {
      long female = gender("FEMALE");
      long male = gender("MALE");
      long other = Math.max(0, applicantIds.size() - female - male);
      return List.of(
          programmeCode + " · " + programmeName,
          academicUnit,
          number(applicationIds.size()),
          number(applicantIds.size()),
          number(choiceIds.size()),
          number(rank(1)),
          number(rank(2)),
          number(rank(3)),
          number(female),
          number(male),
          number(other),
          number(offered.size()),
          number(accepted.size()),
          number(pending.size()));
    }

    private long rank(int rank) {
      return ranks.getOrDefault(rank, Set.of()).size();
    }

    private long gender(String gender) {
      return genders.entrySet().stream()
          .filter(entry -> gender.equalsIgnoreCase(entry.getKey()))
          .mapToLong(entry -> entry.getValue().size())
          .sum();
    }
  }
}
