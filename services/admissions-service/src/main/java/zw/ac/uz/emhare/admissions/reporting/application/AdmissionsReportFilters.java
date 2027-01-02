package zw.ac.uz.emhare.admissions.reporting.application;

import java.util.*;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsPipelineReportRepository;
import zw.ac.uz.emhare.common.report.ReportHeader.Field;

/**
 * Resolve only the selected Admissions filters, including for saved report jobs. @author Tinashe K
 */
final class AdmissionsReportFilters {
  private AdmissionsReportFilters() {}

  static List<Field> labels(
      AdmissionsPipelineReportQuery scope, AdmissionsPipelineReportRepository repository) {
    var fields = new ArrayList<Field>();
    add(fields, repository, "intakes", "Intake", scope.intakeId());
    if (scope.academicUnit() != null)
      fields.add(new Field("Unit tree", scope.academicUnit().name()));
    if (scope.applicationStatus() != null) {
      var status = scope.applicationStatus().name().toLowerCase(Locale.ROOT).replace('_', ' ');
      fields.add(
          new Field("Status", Character.toUpperCase(status.charAt(0)) + status.substring(1)));
    }
    add(fields, repository, "programmes", "Programme", scope.programmeId());
    add(fields, repository, "applicationTypes", "Route", scope.applicationTypeId());
    if (scope.categoryCode() != null) fields.add(new Field("Category", scope.categoryCode()));
    if (scope.genderCode() != null) fields.add(new Field("Gender", scope.genderCode()));
    if (scope.paidFrom() != null) fields.add(new Field("Paid from", scope.paidFrom().toString()));
    if (scope.paidTo() != null) fields.add(new Field("Paid to", scope.paidTo().toString()));
    return fields;
  }

  private static void add(
      List<Field> fields,
      AdmissionsPipelineReportRepository repository,
      String resource,
      String label,
      UUID id) {
    if (id == null) return;
    String value =
        repository.options(resource, Map.of("ids", id.toString(), "size", "1")).items().stream()
            .map(
                option ->
                    String.join(
                        " · ",
                        java.util.stream.Stream.of(option.code(), option.name())
                            .filter(Objects::nonNull)
                            .distinct()
                            .toList()))
            .findFirst()
            .orElse("Unavailable");
    fields.add(new Field(label, value));
  }
}
