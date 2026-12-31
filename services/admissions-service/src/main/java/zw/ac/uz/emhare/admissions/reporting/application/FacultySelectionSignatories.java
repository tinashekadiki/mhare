package zw.ac.uz.emhare.admissions.reporting.application;

import java.time.*;
import java.util.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.common.report.ReportHeader.Signatory;
import zw.ac.uz.emhare.common.report.ReportSignatories;

/** An office holder can sign only for their assigned unit and term. @author Tinashe K */
@Component
@ConfigurationProperties("emhare.admissions.faculty-selection")
public class FacultySelectionSignatories implements ReportSignatories<UUID> {
  public record Appointment(
      UUID unitId, String role, String name, String designation, LocalDate from, LocalDate until) {}

  private List<Appointment> appointments = List.of();

  public void setAppointments(List<Appointment> appointments) {
    this.appointments = List.copyOf(appointments);
  }

  private static Signatory manual(String role) {
    return new Signatory(
        role,
        "Name ____________________________________",
        "Designation __________________________________");
  }

  @Override
  public List<Signatory> resolve(String reportCode, Instant asAt, UUID unitId) {
    if (!AdmissionsReportCode.SELECTION_SCHEDULES.name().equals(reportCode)) return List.of();
    // Faculty selection is signed on paper until the university supplies appointments.
    if (appointments.isEmpty()) {
      return List.of(manual("Faculty review"), manual("Selection"));
    }
    if (unitId == null) return List.of();
    var date = asAt.atZone(ZoneId.of("Africa/Harare")).toLocalDate();
    return appointments.stream()
        .filter(a -> unitId.equals(a.unitId()))
        .filter(a -> !date.isBefore(a.from()) && (a.until() == null || !date.isAfter(a.until())))
        .map(a -> new Signatory(a.role(), a.name(), a.designation()))
        .toList();
  }
}
