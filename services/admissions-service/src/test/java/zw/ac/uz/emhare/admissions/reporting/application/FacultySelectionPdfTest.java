package zw.ac.uz.emhare.admissions.reporting.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.stream.IntStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.admissions.reporting.application.FacultySelectionSignatories.Appointment;
import zw.ac.uz.emhare.common.report.ReportHeader.Signatory;

/**
 * @author Tinashe K
 */
class FacultySelectionPdfTest {
  private static final Instant SNAPSHOT = Instant.parse("2026-12-31T22:15:00Z");
  private static final String REPORT = AdmissionsReportCode.SELECTION_SCHEDULES.name();

  @Test
  void onlyEffectiveOfficeHoldersWithinTheSelectedUnitCanSign() {
    var policy = new FacultySelectionSignatories();
    UUID unit = UUID.randomUUID();
    var day = LocalDate.of(2027, 1, 1);
    assertThat(policy.resolve(REPORT, SNAPSHOT, unit))
        .hasSize(2)
        .allSatisfy(
            person -> {
              assertThat(person.name()).isEmpty();
              assertThat(person.office()).isEmpty();
            });
    policy.setAppointments(
        List.of(
            new Appointment(unit, "Review", "A. Example", "Chairperson", day, day),
            new Appointment(
                unit, "Review", "Former", "Chairperson", day.minusYears(1), day.minusDays(1)),
            new Appointment(unit, "Review", "Next", "Chairperson", day.plusDays(1), null),
            new Appointment(unit, "Selection", "B. Example", "Dean", day, null),
            new Appointment(UUID.randomUUID(), "Review", "Other", "Dean", day, null)));
    assertThat(policy.resolve(REPORT, SNAPSHOT, unit))
        .containsExactly(
            new Signatory("Review", "A. Example", "Chairperson"),
            new Signatory("Selection", "B. Example", "Dean"));
    assertThat(policy.resolve(REPORT, SNAPSHOT, null)).isEmpty();
    assertThat(policy.resolve("OTHER", SNAPSHOT, unit)).isEmpty();
  }

  private FacultySelectionPdf.Row row(int n, int rank, String intake, String results) {
    return new FacultySelectionPdf.Row(
        n,
        "EMH-FEB2027-0000" + String.format("%04d", n),
        switch (n) {
          case 1 -> "Tariro Moyo\nFemale";
          case 2 -> "Farai Dube\nMale";
          default -> "Rudo Ncube\nFemale";
        },
        intake,
        "Department of Computer Science",
        "HCS · Bachelor of Science Honours Degree in Computer Science",
        rank,
        "2023 · ZIMSEC\nMathematics A\nEnglish Language B\nBiology A\nChemistry B\nPhysics A",
        results,
        "",
        Integer.toString(16 - n));
  }

  @Test
  void printSelectionSheetWithOneScopeAndOnlyOneDecisionColumn() throws Exception {
    var rows =
        IntStream.rangeClosed(1, 3)
            .mapToObj(
                i ->
                    row(
                        i,
                        Math.min(3, i),
                        "February 2027",
                        "2025 · ZIMSEC\nMathematics A\nPhysics "
                            + (i < 3 ? "A" : "B")
                            + "\nChemistry "
                            + (i == 1 ? "A" : "B")))
            .toList();
    var bytes =
        new FacultySelectionPdf(rows)
            .render(
                SNAPSHOT,
                List.of(
                    new Signatory("Faculty review", "A. Example", "Department Chairperson"),
                    new Signatory("Selection", "B. Example", "Dean")));
    Files.write(Path.of("target/faculty-selection-preview.pdf"), bytes);
    Files.write(
        Path.of("target/faculty-selection-manual.pdf"),
        new FacultySelectionPdf(rows)
            .render(SNAPSHOT, new FacultySelectionSignatories().resolve(REPORT, SNAPSHOT, null)));
    try (var pdf = Loader.loadPDF(bytes)) {
      var text = new PDFTextStripper().getText(pdf);
      assertThat(pdf.getPage(0).getMediaBox().getWidth()).isGreaterThan(840);
      assertThat(text)
          .contains(
              "UNIVERSITY OF ZIMBABWE",
              "1 Jan 2027",
              "00:15 CAT",
              "Page 1 of 1",
              "Decision",
              "(Y/N)",
              "A. Example",
              "Signature",
              "Date")
          .containsOnlyOnce("February 2027")
          .containsPattern("(?s)HCS.*HCS.*HCS")
          .containsOnlyOnce("Decision")
          .doesNotContain(
              "Report detail",
              "OPERATIONAL REPORT",
              "report row",
              "Other qualifications",
              "Previous outcome");
    }
  }

  @Test
  void longQualificationDataContinuesAcrossPagesAndOnlyTheFinalPageIsSigned() throws Exception {
    var rows =
        List.of(
            row(1, 1, "February 2027", "Physics A\n".repeat(100) + "Last subject (0)"),
            row(2, 2, "August 2027", "Biology B"));
    var bytes =
        new FacultySelectionPdf(rows)
            .render(
                SNAPSHOT, List.of(new Signatory("Faculty review", "A. Example", "Chairperson")));
    Files.write(Path.of("target/faculty-selection-long.pdf"), bytes);
    try (var pdf = Loader.loadPDF(bytes)) {
      var reader = new PDFTextStripper();
      var text = reader.getText(pdf);
      assertThat(text)
          .contains("February", "August", "Last subject (0)")
          .containsOnlyOnce("Signature");
      assertThat(pdf.getNumberOfPages()).isGreaterThan(1);
      for (int i = 1; i <= pdf.getNumberOfPages(); i++) {
        reader.setStartPage(i);
        reader.setEndPage(i);
        String page = reader.getText(pdf);
        assertThat(page).contains("Decision", "Page " + i + " of " + pdf.getNumberOfPages());
        assertThat(page.contains("Signature")).isEqualTo(i == pdf.getNumberOfPages());
      }
    }
  }

  @Test
  void emptySheetHasNoSignaturesOrInventedData() throws Exception {
    try (var pdf = Loader.loadPDF(new FacultySelectionPdf(List.of()).render(SNAPSHOT, List.of()))) {
      assertThat(new PDFTextStripper().getText(pdf))
          .contains("No records match")
          .doesNotContain("Signature");
    }
  }

  @Test
  void stacksDetailsAndSubjectsWithinTheirColumnsAndUsesOneFullWidthRowPerSigner()
      throws Exception {
    var rows =
        List.of(
            row(1, 1, "February 2027", "2025 · ZIMSEC\nAccounting A\nGeography B"),
            new FacultySelectionPdf.Row(
                2,
                "EMH-AUG2027-00000002",
                "Farai Dube\nMale",
                "August 2027",
                "Engineering",
                "ENG · Civil Engineering",
                2,
                "English C (0)",
                "Physics B",
                "",
                "11"));
    var bytes =
        new FacultySelectionPdf(rows)
            .render(
                SNAPSHOT,
                List.of(
                    new Signatory("Faculty review", "A. Example", "Chairperson"),
                    new Signatory("Selection", "B. Example", "Dean")));
    Files.write(Path.of("target/faculty-selection-mixed.pdf"), bytes);
    try (var pdf = Loader.loadPDF(bytes)) {
      var starts = new HashMap<String, TextPosition>();
      var reader =
          new PDFTextStripper() {
            @Override
            protected void writeString(String text, List<TextPosition> positions) {
              for (String key :
                  List.of(
                      "EMH-FEB",
                      "Tariro",
                      "Female",
                      "Engineering",
                      "ENG ·",
                      "Mathematics",
                      "English Language",
                      "Accounting",
                      "Geography",
                      "A. Example",
                      "B. Example",
                      "Chairperson",
                      "Dean",
                      "Signature",
                      "Date")) {
                if (text.startsWith(key)) starts.putIfAbsent(key, positions.getFirst());
              }
            }
          };
      reader.getText(pdf);
      for (var stack :
          List.of(
              List.of("EMH-FEB", "Tariro", "Female"),
              List.of("Engineering", "ENG ·"),
              List.of("Mathematics", "English Language"),
              List.of("Accounting", "Geography"),
              List.of("A. Example", "B. Example"))) {
        assertThat(starts.keySet()).containsAll(stack);
        assertThat(stack.stream().map(k -> starts.get(k).getXDirAdj()))
            .containsOnly(starts.get(stack.getFirst()).getXDirAdj());
        assertThat(stack.stream().map(k -> starts.get(k).getYDirAdj()))
            .isSorted()
            .doesNotHaveDuplicates();
      }
      assertThat(starts.get("Accounting").getXDirAdj())
          .isGreaterThan(starts.get("Mathematics").getXDirAdj());
      assertThat(starts.get("Chairperson").getYDirAdj())
          .isEqualTo(starts.get("A. Example").getYDirAdj());
      assertThat(starts.get("Dean").getYDirAdj()).isEqualTo(starts.get("B. Example").getYDirAdj());
      assertThat(starts.get("Date").getXDirAdj()).isGreaterThan(680);
    }
  }
}
