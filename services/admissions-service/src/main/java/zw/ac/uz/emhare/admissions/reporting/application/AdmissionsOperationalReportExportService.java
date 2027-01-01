package zw.ac.uz.emhare.admissions.reporting.application;

import java.io.IOException;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Service;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsPipelineReportRepository;
import zw.ac.uz.emhare.common.report.ReportHeader;
import zw.ac.uz.emhare.common.report.ReportHeader.*;
import zw.ac.uz.emhare.common.report.ReportSignatories;

/** Reusable governed CSV/XLSX/PDF renderer for operational report datasets. @author Tinashe K */
@Service
public class AdmissionsOperationalReportExportService {

  private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
  private final AdmissionsOperationalReportService reportService;
  private final Clock clock;
  private final AdmissionsPipelineReportRepository filters;
  private final Optional<ReportSignatories<AdmissionsPipelineReportQuery>> signatories;

  public AdmissionsOperationalReportExportService(
      AdmissionsOperationalReportService reportService,
      Clock clock,
      AdmissionsPipelineReportRepository filters,
      Optional<ReportSignatories<AdmissionsPipelineReportQuery>> signatories) {
    this.filters = filters;
    this.signatories = signatories;
    this.reportService = reportService;
    this.clock = clock;
  }

  public AdmissionsDetailedExport export(
      AdmissionsReportCode reportCode,
      AdmissionsPipelineReportQuery query,
      AdmissionsDetailedExportFormat format) {
    return render(reportService.generate(reportCode, query), format, query);
  }

  public AdmissionsDetailedExport render(
      AdmissionsOperationalReport report,
      AdmissionsDetailedExportFormat format,
      AdmissionsPipelineReportQuery filters) {
    AdmissionsReportCode reportCode = report.definition().code();
    if (reportCode == AdmissionsReportCode.OFFER_LETTERS) {
      throw new IllegalArgumentException(
          "Offer-letter PDFs and emails must be generated from the governed offer-letter"
              + " workspace.");
    }
    String formatCode = format.name();
    if (!report.definition().formats().contains(formatCode)) {
      throw new IllegalArgumentException(formatCode + " is not enabled for this report family.");
    }
    String stem =
        reportCode.name().toLowerCase(Locale.ROOT).replace('_', '-')
            + "-"
            + FILE_TIME.withZone(clock.getZone()).format(report.generatedAt());
    if (format == AdmissionsDetailedExportFormat.PDF)
      return new AdmissionsDetailedExport(pdf(report, filters), "application/pdf", stem + ".pdf");
    return new AdmissionsSpreadsheet<>(
            "Report",
            report.columns().stream().map(AdmissionsOperationalReport.Column::label).toList(),
            report.rows(),
            row -> row)
        .generate(stem, format);
  }

  private byte[] pdf(AdmissionsOperationalReport report, AdmissionsPipelineReportQuery query) {
    try {
      var scope =
          java.util.Objects.requireNonNullElse(query, AdmissionsPipelineReportQuery.empty());
      var header =
          ReportHeader.snapshot(
                  report.definition().title(),
                  Orientation.LANDSCAPE,
                  report.generatedAt(),
                  clock.instant(),
                  AdmissionsReportFilters.labels(scope, filters))
              .withSignatories(
                  signatories
                      .map(
                          policy ->
                              policy.resolve(
                                  report.definition().code().name(), report.generatedAt(), scope))
                      .orElseGet(List::of));
      return AdmissionsOperationalReportPdfRenderer.render(report, header);
    } catch (IOException exception) {
      throw new IllegalStateException(
          "The PDF admissions report could not be generated.", exception);
    }
  }
}
