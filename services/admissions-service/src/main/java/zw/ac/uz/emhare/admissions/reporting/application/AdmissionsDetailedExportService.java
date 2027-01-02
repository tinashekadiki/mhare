package zw.ac.uz.emhare.admissions.reporting.application;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsDetailedExportRow;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsPipelineReportRepository;
import zw.ac.uz.emhare.common.report.ReportHeader;
import zw.ac.uz.emhare.common.report.ReportHeader.*;
import zw.ac.uz.emhare.common.report.ReportPdf;
import zw.ac.uz.emhare.common.report.ReportSignatories;

/** Generates application-level operational reports in portable formats. @author Tinashe K */
@Service
public class AdmissionsDetailedExportService {

  private static final String[] HEADERS = {
    "Application number",
    "Applicant name",
    "Email",
    "Phone",
    "Intake code",
    "Intake name",
    "Application route code",
    "Application route",
    "Status",
    "Payment status",
    "Submitted at",
    "Total points",
    "Applicant category",
    "Gender",
    "Programme choices",
    "O Level",
    "A Level",
    "Other qualifications"
  };
  private static final DateTimeFormatter FILE_TIMESTAMP =
      DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
  private final Optional<ReportSignatories<AdmissionsPipelineReportQuery>> signatories;
  private final AdmissionsPipelineReportRepository reportRepository;
  private final Clock clock;

  public AdmissionsDetailedExportService(
      AdmissionsPipelineReportRepository reportRepository,
      Clock clock,
      Optional<ReportSignatories<AdmissionsPipelineReportQuery>> signatories) {
    this.signatories = signatories;
    this.reportRepository = reportRepository;
    this.clock = clock;
  }

  @Transactional(
      readOnly = true,
      isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ,
      timeout = 480)
  public AdmissionsDetailedExport export(
      AdmissionsPipelineReportQuery query, AdmissionsDetailedExportFormat format) {
    return prepare(query).write(format);
  }

  AdmissionsRunRenderer.Writer prepare(AdmissionsPipelineReportQuery query) {
    Instant generatedAt = Instant.now(clock);
    List<AdmissionsDetailedExportRow> rows = reportRepository.findDetailedExportRows(query);
    var labels = AdmissionsReportFilters.labels(query, reportRepository);
    var signers =
        List.copyOf(
            signatories
                .map(policy -> policy.resolve("DETAILED_APPLICATION_REGISTER", generatedAt, query))
                .orElseGet(List::of));
    return format -> {
      AdmissionsReportJobs.checkLimit(format, rows.size());
      String stem =
          "admissions-applications-" + FILE_TIMESTAMP.withZone(clock.getZone()).format(generatedAt);
      if (format == AdmissionsDetailedExportFormat.PDF)
        return new AdmissionsDetailedExport(
            pdf(rows, generatedAt, labels, signers), "application/pdf", stem + ".pdf");
      return new AdmissionsSpreadsheet<>(
              "Applications", List.of(HEADERS), rows, AdmissionsDetailedExportService::values)
          .generate(
              stem,
              format,
              ReportHeader.snapshot(
                      "Admissions application register",
                      Orientation.LANDSCAPE,
                      generatedAt,
                      generatedAt,
                      labels)
                  .withSignatories(signers));
    };
  }

  private byte[] pdf(
      List<AdmissionsDetailedExportRow> rows,
      Instant generatedAt,
      List<Field> labels,
      List<Signatory> signers) {
    var register = new AdmissionsApplicationRegister(rows, labels);
    var header =
        ReportHeader.snapshot(
                "Admissions application register",
                Orientation.LANDSCAPE,
                generatedAt,
                generatedAt,
                register.filters())
            .withSignatories(signers);
    var output = new ReportOutput();
    try {
      ReportPdf.write(header, output, register::draw);
      return output.toByteArray();
    } catch (IOException exception) {
      throw new IllegalStateException(
          "The PDF admissions report could not be generated.", exception);
    }
  }

  private static List<String> values(AdmissionsDetailedExportRow row) {
    return List.of(
        text(row.applicationNumber()),
        text(row.applicantName()),
        text(row.primaryEmail()),
        text(row.primaryPhone()),
        text(row.intakeCode()),
        text(row.intakeName()),
        text(row.applicationTypeCode()),
        text(row.applicationTypeName()),
        text(row.applicationStatus()),
        text(row.paymentStatus()),
        instant(row.submittedAt()),
        decimal(row.calculatedTotalPoints()),
        text(row.applicantCategoryCode()),
        text(row.genderCode()),
        text(row.programmeChoices()),
        text(row.oLevelResults()),
        text(row.aLevelResults()),
        text(row.otherQualifications()));
  }

  private static String text(String value) {
    return value == null ? "" : value;
  }

  private static String instant(Instant value) {
    return value == null ? "" : value.toString();
  }

  private static String decimal(BigDecimal value) {
    return value == null ? "" : value.stripTrailingZeros().toPlainString();
  }
}
