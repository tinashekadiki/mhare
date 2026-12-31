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
    add(fields, repository, "programmes", "Programme", scope.programmeId());
    add(fields, repository, "applicationTypes", "Route", scope.applicationTypeId());
    if (scope.categoryCode() != null) fields.add(new Field("Category", scope.categoryCode()));
    if (scope.genderCode() != null) fields.add(new Field("Gender", scope.genderCode()));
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
            .map(option -> Objects.requireNonNullElse(option.code(), option.id()))
            .findFirst()
            .orElse(id.toString());
    fields.add(new Field(label, value));
  }
}
