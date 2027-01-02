package zw.ac.uz.emhare.admissions.reporting.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * @author Tinashe K
 */
class AdmissionsReportCatalogueServiceTest {

  @Test
  void exposesEveryApprovedAdmissionsReportFamilyWithGovernedFormats() {
    AdmissionsReportCatalogueService service = new AdmissionsReportCatalogueService();

    List<AdmissionsReportDefinition> reports = service.catalogue();

    assertThat(reports)
        .extracting(AdmissionsReportDefinition::code)
        .containsExactly(
            AdmissionsReportCode.APPLICATION_DEMAND,
            AdmissionsReportCode.EXECUTIVE_STATISTICS,
            AdmissionsReportCode.APPLICANT_REGISTERS,
            AdmissionsReportCode.SPECIAL_CATEGORY_REGISTERS,
            AdmissionsReportCode.SELECTION_SCHEDULES,
            AdmissionsReportCode.INTAKE_MOVEMENTS,
            AdmissionsReportCode.ADMISSIONS_ANALYSIS,
            AdmissionsReportCode.OFFER_LETTERS,
            AdmissionsReportCode.PAYMENTS_RECEIVED);
    assertThat(reports)
        .allSatisfy(report -> assertThat(report.formats()).contains("CSV", "XLSX", "PDF"));
    assertThat(reports.get(7).formats()).doesNotContain("EMAIL");
  }
}
