package zw.ac.uz.emhare.admissions.reporting.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.*;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsOutcomesRegister;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsOutcomesRegister.*;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsReportSnapshots;

/**
 * @author Tinashe K
 */
class AdmissionsOutcomesServiceTest {
  private final AdmissionsOutcomesRegister register = mock(AdmissionsOutcomesRegister.class);
  private final AdmissionsReportSnapshots snapshots = mock(AdmissionsReportSnapshots.class);
  private final AdmissionsOutcomesService service =
      new AdmissionsOutcomesService(register, snapshots);
  private final UUID actor = UUID.randomUUID();
  private final CoreCurrentUserProfile profile =
      new CoreCurrentUserProfile(
          new CoreUserSummary(
              actor, actor, "staff", "staff@example.test", "Admissions Staff", "ACTIVE"),
          List.of(),
          List.of(),
          List.of("ADMISSIONS_CASE_READ", "ADMISSIONS_REPORT_EXPORT"),
          true);

  @Test
  void refusesAnOversizedRegisterRatherThanTruncating() {
    when(register.outcomes(Map.of(), 5001, 0)).thenReturn(new Page(List.of(), 5001));
    assertThatThrownBy(
            () -> service.export(profile, Map.of(), AdmissionsDetailedExportFormat.PDF).content())
        .isInstanceOf(AdmissionsReportJobs.ExportCapacityExceeded.class);
    verifyNoInteractions(snapshots);
  }

  @Test
  void rejectedProgrammeIsTheSameInEveryFormat() throws Exception {
    var filters = Map.of("programmeId", UUID.randomUUID().toString(), "outcome", "REJECTED");
    var decision =
        new Outcome(
            UUID.randomUUID(),
            "Test Applicant",
            "APP-123",
            null,
            UUID.randomUUID(),
            "AUG27",
            "Undergraduate",
            "HCS",
            "Computer Science",
            "2027-01-01",
            "REJECTED",
            "Computing",
            "HCS · Computer Science");
    when(register.outcomes(filters, 5001, 0)).thenReturn(new Page(List.of(decision), 1));
    var report = service.prepare(profile, filters);
    var csv =
        new String(
            report.write(AdmissionsDetailedExportFormat.CSV).content(),
            java.nio.charset.StandardCharsets.UTF_8);
    assertThat(csv)
        .contains("\"HCS\",\"Computer Science\",\"2027-01-01\",\"Rejected\",\"Rejected\"");
    try (var pdf = Loader.loadPDF(report.write(AdmissionsDetailedExportFormat.PDF).content());
        var workbook =
            new org.apache.poi.xssf.usermodel.XSSFWorkbook(
                new java.io.ByteArrayInputStream(
                    report.write(AdmissionsDetailedExportFormat.XLSX).content()))) {
      assertThat(new PDFTextStripper().getText(pdf))
          .contains("APP-123", "HCS", "Computer Science", "Rejected")
          .doesNotContain("Accepted");
      var sheet = workbook.getSheetAt(0);
      var row = sheet.getRow(sheet.getLastRowNum());
      assertThat(row.getCell(1).toString()).isEqualTo("APP-123");
      assertThat(row.getCell(6).toString()).isEqualTo("HCS");
      assertThat(row.getCell(9).toString()).isEqualTo("Rejected");
      assertThat(row.getCell(10).toString()).isEqualTo("Rejected");
    }
    verify(register).outcomes(filters, 5001, 0);
  }

  @Test
  void storesTheWholeLandscapeRegisterWithPageNumbersAndWrappedRows() throws Exception {
    var students = new ArrayList<Outcome>();
    for (int index = 1; index <= 70; index++) {
      students.add(
          new Outcome(
              UUID.randomUUID(),
              "Tendai Example",
              "APP-" + index,
              null,
              UUID.randomUUID(),
              "FEB27",
              "Undergraduate",
              "HCS",
              "Computer Science and Artificial Intelligence with a specialisation in Information"
                  + " Systems",
              null,
              index == 1 ? "CONVERTED" : "REJECTED",
              "Computing",
              "HCS · Computer Science and Artificial Intelligence with a specialisation in"
                  + " Information Systems"));
    }
    when(register.outcomes(Map.of(), 5001, 0)).thenReturn(new Page(students, students.size()));
    UUID job = UUID.randomUUID();
    when(snapshots.create("outcomes/" + actor, AdmissionsReportCode.APPLICANT_REGISTERS, "PDF"))
        .thenReturn(new AdmissionsReportSnapshots.Job(job, "QUEUED", "PDF", null));
    byte[] bytes = service.export(profile, Map.of(), AdmissionsDetailedExportFormat.PDF).content();
    verify(snapshots)
        .saveFile(
            job, new AdmissionsDetailedExport(bytes, "application/pdf", "outcomes-report.pdf"));
    try (var pdf = Loader.loadPDF(bytes)) {
      int count = pdf.getNumberOfPages();
      assertThat(count).isGreaterThan(1);
      var page = pdf.getPage(0).getMediaBox();
      assertThat(page.getWidth()).isGreaterThan(page.getHeight());
      var text = new PDFTextStripper().getText(pdf).replaceAll("\\s+", " ");
      assertThat(text)
          .contains(
              "Accepted",
              "Converted",
              "Rejected",
              "APP-1",
              "APP-70",
              "Page " + count + " of " + count,
              "Information Systems")
          .doesNotContain("null", "Signature");
    }
  }
}
