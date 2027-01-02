package zw.ac.uz.emhare.admissions.reporting.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsReportSnapshots;

/**
 * @author Tinashe K
 */
class AdmissionsRunRendererTest {
  @Test
  void allFormatsShareOnePreparedRegisterAndTheSamePageSeries() throws Exception {
    var snapshots = mock(AdmissionsReportSnapshots.class);
    var reports = mock(AdmissionsOperationalReportService.class);
    var exports = mock(AdmissionsOperationalReportExportService.class);
    var registers = mock(AdmissionsDetailedExportService.class);
    var units = mock(ReportAcademicUnits.class);
    var selection = mock(FacultySelectionSheet.class);
    var outcomes = mock(AdmissionsOutcomesService.class);
    var identity = mock(CoreIdentityClient.class);
    var renderer =
        new AdmissionsRunRenderer(
            snapshots, reports, exports, registers, units, selection, outcomes, identity);
    var id = UUID.randomUUID();
    var actor = new TestingAuthenticationToken("reviewer", null);
    var profile = mock(CoreIdentityClient.CoreCurrentUserProfile.class);
    when(identity.syncCurrentUser(actor)).thenReturn(profile);
    AdmissionsRunRenderer.Writer writer =
        format ->
            new AdmissionsDetailedExport(
                format.name().getBytes(),
                "application/octet-stream",
                "app." + format.name().toLowerCase(Locale.ROOT));
    when(selection.prepare(profile, Map.of())).thenReturn(writer);
    when(outcomes.prepare(profile, Map.of())).thenReturn(writer);
    when(registers.prepare(any())).thenReturn(writer);
    when(exports.prepare(any(), any()))
        .thenAnswer(
            call -> {
              var report = call.<AdmissionsOperationalReport>getArgument(0);
              assertThat(report.rows().get(100)).containsExactly("last");
              return writer;
            });
    var first =
        new AdmissionsOperationalReport.Results(
            null,
            Instant.now(),
            List.of(),
            List.of(),
            Collections.nCopies(100, List.of("record")),
            List.of(),
            List.of(),
            101);
    var last =
        new AdmissionsOperationalReport.Results(
            null,
            first.generatedAt(),
            List.of(),
            List.of(),
            List.of(List.of("last")),
            List.of(),
            List.of(),
            101);
    when(snapshots.page(eq(id), eq("reviewer"), any(), any())).thenReturn(first, last, first, last);
    for (var code :
        List.of("selection", "outcomes", "detailed", "APPLICANT_REGISTERS", "APPLICATION_DEMAND")) {
      var progress = new ArrayList<Integer>();
      var files =
          renderer.render(
              id,
              actor,
              code,
              code.equals("detailed")
                  ? Map.of("intakeId", id.toString(), "applicationStatus", "CONVERTED")
                  : Map.of(),
              progress::add);
      assertThat(files.stem()).isEqualTo("app");
      assertThat(files.pdf()).containsExactly("PDF".getBytes());
      assertThat(files.csv()).containsExactly("CSV".getBytes());
      assertThat(files.xlsx()).containsExactly("XLSX".getBytes());
      assertThat(progress).containsExactly(2, 3);
    }
    verify(registers).prepare(any());
    verify(selection).prepare(profile, Map.of());
    verify(outcomes).prepare(profile, Map.of());
    for (var key : List.of("applicationStatus", "academicUnitId", "paidFrom", "paidTo"))
      assertThatThrownBy(
              () ->
                  renderer.render(id, actor, "APPLICATION_DEMAND", Map.of(key, "invalid"), i -> {}))
          .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                renderer.render(
                    id, actor, "PAYMENTS_RECEIVED", Map.of("applicationStatus", "PAID"), i -> {}))
        .isInstanceOf(IllegalArgumentException.class);
    var unit = UUID.randomUUID();
    var scope =
        new AdmissionsPipelineReportQuery.AcademicUnitScope(
            List.of(unit), false, "Science", List.of(unit));
    when(units.scope(unit)).thenReturn(scope);
    when(snapshots.page(eq(id), eq("reviewer"), any(), any())).thenReturn(first, last);
    renderer.render(
        id,
        actor,
        "PAYMENTS_RECEIVED",
        Map.of("academicUnitId", unit.toString(), "paidFrom", "2027-01-01", "paidTo", "2027-01-31"),
        i -> {});
    verify(reports)
        .prepare(
            eq(AdmissionsReportCode.PAYMENTS_RECEIVED),
            eq(
                AdmissionsPipelineReportQuery.empty()
                    .forRegister(scope, null)
                    .paidBetween(
                        java.time.LocalDate.of(2027, 1, 1), java.time.LocalDate.of(2027, 1, 31))),
            eq(snapshots),
            eq(id));
  }
}
