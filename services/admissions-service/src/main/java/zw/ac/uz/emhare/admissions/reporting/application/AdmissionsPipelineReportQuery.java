package zw.ac.uz.emhare.admissions.reporting.application;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationStatus;

/** Filters for the admissions pipeline operational report. @author Tinashe K */
public record AdmissionsPipelineReportQuery(
    UUID intakeId,
    UUID programmeId,
    UUID applicationTypeId,
    String categoryCode,
    String genderCode,
    AcademicUnitScope academicUnit,
    ApplicationStatus applicationStatus) {

  public record AcademicUnitScope(
      List<UUID> path, boolean hasChildren, String name, List<UUID> ids) {}

  public AdmissionsPipelineReportQuery forRegister(
      AcademicUnitScope unit, ApplicationStatus status) {
    return new AdmissionsPipelineReportQuery(
        intakeId, programmeId, applicationTypeId, categoryCode, genderCode, unit, status);
  }

  public static AdmissionsPipelineReportQuery empty() {
    return of(null, null, null, null, null);
  }

  public static AdmissionsPipelineReportQuery of(
      UUID intakeId,
      UUID programmeId,
      UUID applicationTypeId,
      String categoryCode,
      String genderCode) {
    return new AdmissionsPipelineReportQuery(
        intakeId,
        programmeId,
        applicationTypeId,
        normalizeCode(categoryCode),
        normalizeCode(genderCode),
        null,
        null);
  }

  private static String normalizeCode(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim().toUpperCase(Locale.ROOT);
  }
}
