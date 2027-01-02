package zw.ac.uz.emhare.admissions.reporting.application;

import java.time.LocalDate;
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
    ApplicationStatus applicationStatus,
    LocalDate paidFrom,
    LocalDate paidTo) {

  public AdmissionsPipelineReportQuery(
      UUID intakeId,
      UUID programmeId,
      UUID applicationTypeId,
      String categoryCode,
      String genderCode,
      AcademicUnitScope academicUnit,
      ApplicationStatus applicationStatus) {
    this(
        intakeId,
        programmeId,
        applicationTypeId,
        categoryCode,
        genderCode,
        academicUnit,
        applicationStatus,
        null,
        null);
  }

  public record AcademicUnitScope(
      List<UUID> path, boolean hasChildren, String name, List<UUID> ids) {}

  public AdmissionsPipelineReportQuery forRegister(
      AcademicUnitScope unit, ApplicationStatus status) {
    return new AdmissionsPipelineReportQuery(
        intakeId,
        programmeId,
        applicationTypeId,
        categoryCode,
        genderCode,
        unit,
        status,
        paidFrom,
        paidTo);
  }

  /** The Harare-calendar payment dates for the payments received report, both inclusive. */
  public AdmissionsPipelineReportQuery paidBetween(LocalDate from, LocalDate to) {
    if (from != null && to != null && from.isAfter(to))
      throw new IllegalArgumentException(
          "The paid-from date must be on or before the paid-to date.");
    return new AdmissionsPipelineReportQuery(
        intakeId,
        programmeId,
        applicationTypeId,
        categoryCode,
        genderCode,
        academicUnit,
        applicationStatus,
        from,
        to);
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
