package zw.ac.uz.emhare.admissions.reporting.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.admissions.integration.StudentRecordsReportingClient;
import zw.ac.uz.emhare.admissions.integration.StudentRecordsReportingClient.RegistrationOutcomeResult;
import zw.ac.uz.emhare.admissions.integration.http.StudentRecordsReportingHttpService.RegistrationOutcome;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsIntakeMovementRow;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsOperationalReportRepository;
import zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence.AdmissionsOperationalReportRow;

/**
 * @author Tinashe K
 */
class AdmissionsOperationalReportServiceTest {

  private final AdmissionsOperationalReportRepository repository =
      mock(AdmissionsOperationalReportRepository.class);
  private final StudentRecordsReportingClient studentRecordsClient =
      mock(StudentRecordsReportingClient.class);
  private AdmissionsOperationalReportService service;

  @BeforeEach
  void setUp() {
    service =
        new AdmissionsOperationalReportService(
            repository,
            new AdmissionsReportCatalogueService(),
            studentRecordsClient,
            Clock.fixed(Instant.parse("2026-08-14T09:00:00Z"), ZoneOffset.UTC));
    when(studentRecordsClient.outcomes(org.mockito.ArgumentMatchers.anyList()))
        .thenReturn(new RegistrationOutcomeResult(true, List.of(), null));
  }

  @Test
  void demandCountsApplicationsOnceButEveryRankedChoice() {
    UUID applicationId = UUID.randomUUID();
    AdmissionsOperationalReportRow first =
        row(applicationId, UUID.randomUUID(), 1, "FEMALE", "OFFERED", "ADMIT", "SENT");
    AdmissionsOperationalReportRow second =
        row(applicationId, UUID.randomUUID(), 2, "FEMALE", "OFFERED", null, null);
    when(repository.findRows(AdmissionsPipelineReportQuery.empty()))
        .thenReturn(List.of(first, second));

    AdmissionsOperationalReport report =
        service.generate(
            AdmissionsReportCode.APPLICATION_DEMAND, AdmissionsPipelineReportQuery.empty());

    var fixture =
        new AdmissionsOperationalReport(
            report.definition(),
            report.generatedAt(),
            report.metrics(),
            List.of(
                new AdmissionsOperationalReport.Column("programme", "Programme"),
                new AdmissionsOperationalReport.Column("count", "Count")),
            List.of(List.of("Law", "9"), List.of("Law", "11"), List.of("Science", "35")),
            report.chart(),
            report.notes());
    var page =
        fixture.page(
            java.util.Map.of(
                "size",
                "1",
                "page",
                "1",
                "filter.0",
                "LAW",
                "sort",
                "1",
                "direction",
                "desc",
                "search",
                "aw"));
    var mixed =
        new AdmissionsOperationalReport(
            report.definition(),
            report.generatedAt(),
            report.metrics(),
            fixture.columns(),
            List.of(
                List.of("Law", ""), List.of("10", ""), List.of("Science", ""), List.of("2", "")),
            report.chart(),
            report.notes());
    assertThat(mixed.page(java.util.Map.of("sort", "0")).rows())
        .extracting(row -> row.getFirst())
        .containsExactly("2", "10", "Law", "Science");
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class, () -> fixture.page(java.util.Map.of("sort", "-1")));
    assertThat(page.totalElements()).isEqualTo(2);
    assertThat(page.rows().getFirst()).containsExactly("Law", "9");
    assertThat(fixture.page(java.util.Map.of("page", "100")).rows()).isEmpty();
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class, () -> fixture.page(java.util.Map.of("sort", "2")));
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class, () -> fixture.page(java.util.Map.of("direction", "bad")));
    assertThat(report.rows()).hasSize(1);
    assertThat(report.rows().getFirst()).containsSequence("1", "1", "2", "1", "1", "0", "1");
    assertThat(report.chart().getFirst().value()).isEqualTo(2);
  }

  @Test
  void executiveUsesConfirmedStudentRecordsRegistrationInsteadOfConvertedAsAProxy() {
    UUID applicationId = UUID.randomUUID();
    AdmissionsOperationalReportRow accepted =
        row(applicationId, UUID.randomUUID(), 1, "MALE", "ACCEPTED", "ADMIT", "ACCEPTED");
    when(repository.findRows(AdmissionsPipelineReportQuery.empty())).thenReturn(List.of(accepted));
    when(studentRecordsClient.outcomes(org.mockito.ArgumentMatchers.anyList()))
        .thenReturn(
            new RegistrationOutcomeResult(
                true,
                List.of(
                    new RegistrationOutcome(
                        applicationId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "R260001A",
                        accepted.programmeId(),
                        "HCS",
                        "Computer Science",
                        accepted.intakeId(),
                        "CONFIRMED",
                        Instant.parse("2026-08-14T08:00:00Z"))),
                null));

    AdmissionsOperationalReport report =
        service.generate(
            AdmissionsReportCode.EXECUTIVE_STATISTICS, AdmissionsPipelineReportQuery.empty());

    assertThat(report.rows())
        .anySatisfy(
            values -> {
              assertThat(values.get(0)).isEqualTo("Programme");
              assertThat(values.get(5)).isEqualTo("1");
              assertThat(values.get(7)).isEqualTo("1");
            });
  }

  @Test
  void applicantRegisterUsesOneCurrentStatusAndSpecialCategoriesStayIndependent() {
    UUID applicationId = UUID.randomUUID();
    AdmissionsOperationalReportRow acceptedDisabled =
        row(applicationId, UUID.randomUUID(), 1, "FEMALE", "ACCEPTED", "ADMIT", "ACCEPTED");
    when(repository.findRows(AdmissionsPipelineReportQuery.empty()))
        .thenReturn(List.of(acceptedDisabled));

    AdmissionsOperationalReport registers =
        service.generate(
            AdmissionsReportCode.APPLICANT_REGISTERS, AdmissionsPipelineReportQuery.empty());
    AdmissionsOperationalReport special =
        service.generate(
            AdmissionsReportCode.SPECIAL_CATEGORY_REGISTERS, AdmissionsPipelineReportQuery.empty());

    for (var view : List.of(registers, special)) {
      assertThat(view.columns())
          .extracting(AdmissionsOperationalReport.Column::key)
          .contains("applicationNumber", "applicant")
          .doesNotContain("applicantNumber");
      assertThat(view.rows())
          .allSatisfy(row -> assertThat(row).doesNotContain(acceptedDisabled.applicantNumber()));
    }
    assertThat(registers.columns())
        .extracting(AdmissionsOperationalReport.Column::key)
        .doesNotContain("register");
    assertThat(registers.rows())
        .singleElement()
        .satisfies(row -> assertThat(row.get(4)).isEqualTo("ACCEPTED"));
    assertThat(special.rows())
        .extracting(values -> values.getFirst())
        .contains(
            "Applicants with disabilities", "Staff dependants", "Disabled applicants accepted");
  }

  @Test
  void selectionScheduleAttributesOnlyTheAdmittedProgrammeChoice() {
    UUID applicationId = UUID.randomUUID();
    AdmissionsOperationalReportRow admitted =
        row(applicationId, UUID.randomUUID(), 1, "FEMALE", "ACCEPTED", "ADMIT", "ACCEPTED");
    AdmissionsOperationalReportRow alternative =
        row(applicationId, UUID.randomUUID(), 2, "FEMALE", "ACCEPTED", null, null);
    when(repository.findRows(AdmissionsPipelineReportQuery.empty()))
        .thenReturn(List.of(admitted, alternative));

    AdmissionsOperationalReport report =
        service.generate(
            AdmissionsReportCode.SELECTION_SCHEDULES, AdmissionsPipelineReportQuery.empty());

    assertThat(report.rows())
        .hasSize(3)
        .allSatisfy(
            values -> {
              assertThat(values.get(6)).isEqualTo("1");
              assertThat(values.get(8)).isEqualTo("ADMIT");
            });
  }

  @Test
  void generatesEverySelectionScheduleVariantFromDecisionBackedChoices() {
    AdmissionsOperationalReportRow postgraduate =
        customRow(
            UUID.randomUUID(),
            1,
            "MALE",
            "OFFERED",
            "POSTGRAD",
            "LOCAL",
            null,
            null,
            "ADMIT",
            "ADMITTED",
            "MBA",
            Instant.parse("2026-08-01T09:00:00Z"),
            null);
    AdmissionsOperationalReportRow education =
        customRow(
            UUID.randomUUID(),
            2,
            null,
            "OFFERED",
            "EDUCATION",
            "LOCAL",
            null,
            null,
            null,
            "OFFERED",
            null,
            null,
            null);
    when(repository.findRows(AdmissionsPipelineReportQuery.empty()))
        .thenReturn(List.of(postgraduate, education));

    AdmissionsOperationalReport report =
        service.generate(
            AdmissionsReportCode.SELECTION_SCHEDULES, AdmissionsPipelineReportQuery.empty());

    assertThat(report.rows())
        .extracting(List::getFirst)
        .contains(
            "Postgraduate SAR",
            "Undergraduate SAR",
            "Undergraduate rolling admissions",
            "Trimmed Programme list",
            "Selected-applicant education report");
    assertThat(report.columns()).hasSize(14);
    assertThat(report.rows())
        .allSatisfy(values -> assertThat(values).hasSameSizeAs(report.columns()));
  }

  @Test
  void intakeMovementsRetainAcceptedAndUndecidedAuditEvidence() {
    UUID actor = UUID.randomUUID();
    when(repository.findIntakeMovements(AdmissionsPipelineReportQuery.empty()))
        .thenReturn(
            List.of(
                new AdmissionsIntakeMovementRow(
                    UUID.randomUUID(),
                    "APP-1",
                    "A000001",
                    "Accepted Applicant",
                    "ACCEPTED",
                    UUID.randomUUID(),
                    "JAN-2026",
                    "January",
                    UUID.randomUUID(),
                    "AUG-2026",
                    "August",
                    actor,
                    Instant.parse("2026-08-14T08:00:00Z"),
                    "Deferral approved"),
                new AdmissionsIntakeMovementRow(
                    UUID.randomUUID(),
                    "APP-2",
                    "A000002",
                    "Undecided Applicant",
                    "UNDER_REVIEW",
                    UUID.randomUUID(),
                    null,
                    null,
                    UUID.randomUUID(),
                    null,
                    null,
                    null,
                    null,
                    null)));

    AdmissionsOperationalReport report =
        service.generate(
            AdmissionsReportCode.INTAKE_MOVEMENTS, AdmissionsPipelineReportQuery.empty());

    assertThat(report.metrics().getFirst().value()).isEqualTo("2");
    assertThat(report.rows())
        .extracting(List::getFirst)
        .containsExactly("Accepted applicants moved", "Undecided applicants moved");
    assertThat(report.rows().get(1)).contains("Not recorded");
  }

  @Test
  void statusRegistersCoverDraftUnconfirmedReviewAndFinalOutcomes() {
    List<AdmissionsOperationalReportRow> evidence =
        List.of(
            customRow(
                UUID.randomUUID(),
                null,
                null,
                "DRAFT",
                "UNDERGRAD",
                "LOCAL",
                "NONE",
                null,
                null,
                "PENDING",
                "HCS",
                null,
                null),
            customRow(
                UUID.randomUUID(),
                1,
                "FEMALE",
                "SUBMITTED",
                "UNDERGRAD",
                "LOCAL",
                "NO",
                null,
                null,
                "ELIGIBLE",
                "HCS",
                Instant.parse("2026-08-01T09:00:00Z"),
                null),
            customRow(
                UUID.randomUUID(),
                1,
                "MALE",
                "REJECTED",
                "UNDERGRAD",
                "LOCAL",
                null,
                null,
                "REJECT",
                "NOT_ELIGIBLE",
                "HACC",
                null,
                null),
            customRow(
                UUID.randomUUID(),
                1,
                "MALE",
                "WITHDRAWN",
                "UNDERGRAD",
                "LOCAL",
                "NO_DISABILITY",
                null,
                null,
                "PENDING",
                "HENG",
                null,
                null));
    when(repository.findRows(AdmissionsPipelineReportQuery.empty())).thenReturn(evidence);

    AdmissionsOperationalReport report =
        service.generate(
            AdmissionsReportCode.APPLICANT_REGISTERS, AdmissionsPipelineReportQuery.empty());

    assertThat(report.rows())
        .extracting(values -> values.get(4))
        .containsExactlyInAnyOrder("DRAFT", "SUBMITTED", "REJECTED", "WITHDRAWN");
  }

  @Test
  void eachSchoolCountsTheApplicantOnceAcrossTwoChoices() {
    UUID applicationId = UUID.randomUUID();
    when(repository.findRows(AdmissionsPipelineReportQuery.empty()))
        .thenReturn(
            List.of(
                row(
                    applicationId,
                    UUID.randomUUID(),
                    1,
                    "FEMALE",
                    "ACCEPTED",
                    "ADMITTED",
                    "ACCEPTED"),
                row(applicationId, UUID.randomUUID(), 2, "FEMALE", "ACCEPTED", null, null)));
    var report =
        service.generate(
            AdmissionsReportCode.ADMISSIONS_ANALYSIS, AdmissionsPipelineReportQuery.empty());
    assertThat(report.rows())
        .contains(
            List.of("School/institution", "UZ High School", "1", "1", "2", "1"),
            List.of("School/institution", "East School", "1", "1", "2", "1"));
  }

  @Test
  void analysisGroupsNullAndRankedDimensionsWithoutInflatingDistinctCounts() {
    UUID applicationId = UUID.randomUUID();
    AdmissionsOperationalReportRow noChoice =
        customRow(
            applicationId,
            null,
            null,
            "UNDER_REVIEW",
            "UNDERGRAD",
            "LOCAL",
            null,
            null,
            null,
            "PENDING",
            null,
            null,
            null);
    AdmissionsOperationalReportRow ranked =
        customRow(
            applicationId,
            11,
            "OTHER",
            "ACCEPTED",
            "UNDERGRAD",
            "LOCAL",
            null,
            null,
            "ADMIT",
            "ADMITTED",
            "HCS",
            Instant.parse("2026-08-01T09:00:00Z"),
            null);
    AdmissionsOperationalReportRow first =
        customRow(
            UUID.randomUUID(),
            1,
            "",
            "UNDER_REVIEW",
            null,
            "LOCAL",
            null,
            null,
            null,
            "PENDING",
            "",
            null,
            null);
    AdmissionsOperationalReportRow second =
        customRow(
            UUID.randomUUID(),
            2,
            "FEMALE",
            "UNDER_REVIEW",
            "UNDERGRAD",
            "LOCAL",
            null,
            null,
            null,
            "PENDING",
            "HENG",
            null,
            null);
    AdmissionsOperationalReportRow third =
        customRow(
            UUID.randomUUID(),
            3,
            "MALE",
            "UNDER_REVIEW",
            "UNDERGRAD",
            "LOCAL",
            null,
            null,
            null,
            "PENDING",
            "HACC",
            null,
            null);
    AdmissionsOperationalReportRow fourth =
        customRow(
            UUID.randomUUID(),
            4,
            "OTHER",
            "UNDER_REVIEW",
            "UNDERGRAD",
            "LOCAL",
            null,
            null,
            null,
            "PENDING",
            "HLAW",
            null,
            null);
    when(repository.findRows(AdmissionsPipelineReportQuery.empty()))
        .thenReturn(List.of(noChoice, ranked, first, second, third, fourth));

    AdmissionsOperationalReport report =
        service.generate(
            AdmissionsReportCode.ADMISSIONS_ANALYSIS, AdmissionsPipelineReportQuery.empty());

    assertThat(report.rows())
        .anySatisfy(values -> assertThat(values).contains("Choice rank", "No choice"));
    assertThat(report.rows())
        .anySatisfy(values -> assertThat(values).contains("Choice rank", "11th"));
    assertThat(report.rows())
        .anySatisfy(values -> assertThat(values).contains("Choice rank", "1st"));
    assertThat(report.rows())
        .anySatisfy(values -> assertThat(values).contains("Choice rank", "2nd"));
    assertThat(report.rows())
        .anySatisfy(values -> assertThat(values).contains("Choice rank", "3rd"));
    assertThat(report.rows())
        .anySatisfy(values -> assertThat(values).contains("Choice rank", "4th"));
    assertThat(report.chart()).isNotEmpty();
  }

  @Test
  void specialCategoriesExcludeStaffMembersWithoutADependantDeclarationAndExplicitNoDisability() {
    AdmissionsOperationalReportRow notAcceptedDisabled =
        customRow(
            UUID.randomUUID(),
            1,
            "FEMALE",
            "UNDER_REVIEW",
            "UNDERGRAD",
            "LOCAL",
            "HEARING",
            null,
            null,
            "ELIGIBLE",
            "HCS",
            null,
            null);
    AdmissionsOperationalReportRow explicitNo =
        customRow(
            UUID.randomUUID(),
            1,
            "MALE",
            "UNDER_REVIEW",
            "UNDERGRAD",
            "LOCAL",
            " not_disabled ",
            "PRIVATE",
            null,
            "ELIGIBLE",
            "HACC",
            null,
            null);
    AdmissionsOperationalReportRow blank =
        customRow(
            UUID.randomUUID(),
            1,
            "MALE",
            "UNDER_REVIEW",
            "UNDERGRAD",
            "LOCAL",
            " ",
            "STAFF",
            null,
            "ELIGIBLE",
            "HENG",
            null,
            null);
    when(repository.findRows(AdmissionsPipelineReportQuery.empty()))
        .thenReturn(List.of(notAcceptedDisabled, explicitNo, blank));

    AdmissionsOperationalReport report =
        service.generate(
            AdmissionsReportCode.SPECIAL_CATEGORY_REGISTERS, AdmissionsPipelineReportQuery.empty());

    assertThat(report.rows())
        .extracting(List::getFirst)
        .containsExactlyInAnyOrder(
            "Applicants with disabilities", "Disabled applicants not accepted");
  }

  @Test
  void offerRegisterKeepsDomicileStudyLevelPublicationAndDeliveryDimensions() {
    AdmissionsOperationalReportRow internationalTransfer =
        customRow(
            UUID.randomUUID(),
            1,
            "FEMALE",
            "OFFERED",
            "TRANSFER",
            "INTERNATIONAL",
            null,
            null,
            "ADMIT",
            "ADMITTED",
            "HCS",
            null,
            null);
    AdmissionsOperationalReportRow localPostgraduate =
        customRow(
            UUID.randomUUID(),
            1,
            "MALE",
            "ACCEPTED",
            "MBA",
            "LOCAL",
            null,
            null,
            "ADMIT",
            "ADMITTED",
            "MBA",
            null,
            Instant.parse("2026-08-14T09:00:00Z"));
    AdmissionsOperationalReportRow internationalUndergraduate =
        customRow(
            UUID.randomUUID(),
            1,
            "OTHER",
            "OFFERED",
            "UNDERGRAD",
            "INTERNATIONAL",
            null,
            null,
            "ADMIT",
            "ADMITTED",
            "HENG",
            null,
            null);
    when(repository.findRows(AdmissionsPipelineReportQuery.empty()))
        .thenReturn(List.of(internationalTransfer, localPostgraduate, internationalUndergraduate));

    AdmissionsOperationalReport report =
        service.generate(AdmissionsReportCode.OFFER_LETTERS, AdmissionsPipelineReportQuery.empty());

    assertThat(report.rows())
        .extracting(List::getFirst)
        .containsExactly(
            "International transfer", "Local postgraduate", "International undergraduate");
    assertThat(report.rows())
        .extracting(values -> values.get(7))
        .contains("Published", "Not published");
  }

  @Test
  void executiveWithholdsRegistrationTotalsAndExplainsStudentRecordsFailure() {
    AdmissionsOperationalReportRow row =
        customRow(
            UUID.randomUUID(),
            3,
            "MALE",
            "CONVERTED",
            "UNDERGRAD",
            "LOCAL",
            null,
            null,
            "ADMIT",
            "CONVERTED",
            "HCS",
            null,
            null);
    when(repository.findRows(AdmissionsPipelineReportQuery.empty())).thenReturn(List.of(row));
    when(studentRecordsClient.outcomes(org.mockito.ArgumentMatchers.anyList()))
        .thenReturn(new RegistrationOutcomeResult(false, List.of(), "Student Records unavailable"));

    AdmissionsOperationalReport report =
        service.generate(
            AdmissionsReportCode.EXECUTIVE_STATISTICS, AdmissionsPipelineReportQuery.empty());

    assertThat(report.notes()).contains("Student Records unavailable");
    assertThat(report.rows()).allSatisfy(values -> assertThat(values.get(7)).isEqualTo("0"));
  }

  @Test
  void demandHandlesUnrankedMaleAndOtherGenderChoicesAndSkipsApplicationsWithoutAChoice() {
    UUID applicationId = UUID.randomUUID();
    AdmissionsOperationalReportRow male =
        customRow(
            applicationId,
            3,
            "MALE",
            "UNDER_REVIEW",
            "UNDERGRAD",
            "LOCAL",
            null,
            null,
            null,
            "REQUIRES_REVIEW",
            "HCS",
            null,
            null);
    AdmissionsOperationalReportRow other =
        customRow(
            UUID.randomUUID(),
            null,
            null,
            "UNDER_REVIEW",
            "UNDERGRAD",
            "LOCAL",
            null,
            null,
            "WAITLIST",
            "PENDING",
            "HENG",
            null,
            null);
    AdmissionsOperationalReportRow noChoice =
        customRow(
            UUID.randomUUID(),
            null,
            "FEMALE",
            "DRAFT",
            "UNDERGRAD",
            "LOCAL",
            null,
            null,
            null,
            "PENDING",
            null,
            null,
            null);
    when(repository.findRows(AdmissionsPipelineReportQuery.empty()))
        .thenReturn(List.of(male, other, noChoice));

    AdmissionsOperationalReport report =
        service.generate(
            AdmissionsReportCode.APPLICATION_DEMAND, AdmissionsPipelineReportQuery.empty());

    assertThat(report.rows()).hasSize(2);
    assertThat(report.metrics().getFirst().value()).isEqualTo("3");
  }

  private static AdmissionsOperationalReportRow row(
      UUID applicationId,
      UUID choiceId,
      int rank,
      String gender,
      String applicationStatus,
      String decision,
      String offerStatus) {
    UUID programmeId =
        UUID.nameUUIDFromBytes("programme".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    UUID offerId = offerStatus == null ? null : UUID.randomUUID();
    return new AdmissionsOperationalReportRow(
        applicationId,
        UUID.nameUUIDFromBytes(("applicant-" + applicationId).getBytes()),
        "APP-001",
        "A000001",
        "Tariro Moyo",
        Instant.parse("2026-08-01T09:00:00Z"),
        applicationStatus,
        new BigDecimal("14"),
        UUID.nameUUIDFromBytes("intake".getBytes()),
        "AUG-2026",
        "August 2026",
        UUID.nameUUIDFromBytes("type".getBytes()),
        "UNDERGRAD",
        "Undergraduate",
        "LOCAL",
        gender,
        "VISUAL_IMPAIRMENT",
        "SELF",
        true,
        choiceId,
        rank,
        decision == null ? "ELIGIBLE" : "ADMITTED",
        programmeId,
        "HCS",
        "Computer Science",
        "Faculty of Science",
        "A_LEVEL 2025 Mathematics A",
        new BigDecimal("6"),
        "Physics 4 × 1.5",
        List.of("UZ High School", "East School"),
        decision,
        decision == null ? null : Instant.parse("2026-08-10T09:00:00Z"),
        offerId,
        offerId == null ? null : "OFF-001",
        offerStatus,
        offerId == null ? null : "FIRM",
        offerId == null ? null : Instant.parse("2026-08-11T09:00:00Z"),
        offerId == null ? null : "SENT",
        "ACCEPTED".equals(offerStatus) ? "ACCEPTED" : null);
  }

  private static AdmissionsOperationalReportRow customRow(
      UUID applicationId,
      Integer rank,
      String gender,
      String applicationStatus,
      String applicationTypeCode,
      String category,
      String disability,
      String sponsor,
      String decision,
      String choiceStatus,
      String programmeCode,
      Instant submittedAt,
      Instant publishedAt) {
    UUID choiceId = programmeCode == null && rank == null ? null : UUID.randomUUID();
    UUID programmeId =
        programmeCode == null
            ? UUID.randomUUID()
            : UUID.nameUUIDFromBytes(programmeCode.getBytes());
    UUID offerId = decision == null ? null : UUID.randomUUID();
    return new AdmissionsOperationalReportRow(
        applicationId,
        UUID.nameUUIDFromBytes(("applicant-" + applicationId).getBytes()),
        "APP-" + applicationId.toString().substring(0, 6),
        "A" + applicationId.toString().substring(0, 6),
        "Report Applicant",
        submittedAt,
        applicationStatus,
        null,
        UUID.randomUUID(),
        null,
        null,
        UUID.randomUUID(),
        applicationTypeCode,
        applicationTypeCode,
        category,
        gender,
        disability,
        sponsor,
        null,
        choiceId,
        rank,
        choiceStatus,
        programmeId,
        programmeCode,
        null,
        null,
        null,
        null,
        null,
        List.of(),
        decision,
        decision == null ? null : Instant.parse("2026-08-10T09:00:00Z"),
        offerId,
        offerId == null ? null : "OFF-" + applicationId.toString().substring(0, 6),
        offerId == null ? null : applicationStatus,
        offerId == null ? null : "FIRM",
        publishedAt,
        offerId == null ? null : "SENT",
        "ACCEPTED".equals(applicationStatus) ? "ACCEPTED" : null);
  }

  @Test
  void applicantsAreCountedOnlyByTheirFirstChoice() {
    var firstChoiceApplicant =
        row(UUID.randomUUID(), UUID.randomUUID(), 1, "FEMALE", "UNDER_REVIEW", null, null);
    var secondChoiceApplicant =
        row(UUID.randomUUID(), UUID.randomUUID(), 2, "MALE", "UNDER_REVIEW", null, null);
    var query = AdmissionsPipelineReportQuery.empty();
    when(repository.findRows(query))
        .thenReturn(List.of(firstChoiceApplicant, secondChoiceApplicant));

    var demand = service.generate(AdmissionsReportCode.APPLICATION_DEMAND, query);
    assertThat(demand.metrics())
        .contains(
            new AdmissionsOperationalReport.Metric("Applications", "2"),
            new AdmissionsOperationalReport.Metric("Applicants", "1"));
    // Applications 2, applicants 1, choices 2, 1st 1, 2nd 1, 3rd 0, female 1, male 0, other 0.
    assertThat(demand.rows().getFirst().subList(2, 11))
        .containsExactly("2", "1", "2", "1", "1", "0", "1", "0", "0");
    assertThat(demand.notes().getFirst()).contains("1st choice");

    var executive = service.generate(AdmissionsReportCode.EXECUTIVE_STATISTICS, query);
    assertThat(executive.rows())
        .filteredOn(row -> row.getFirst().equals("Programme"))
        .singleElement()
        .satisfies(row -> assertThat(row.subList(2, 4)).containsExactly("2", "1"));

    var snapshots =
        mock(
            zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence
                .AdmissionsReportSnapshots.class);
    org.mockito.Mockito.doAnswer(
            invocation -> {
              java.util.function.Consumer<AdmissionsOperationalReportRow> sink =
                  invocation.getArgument(1);
              sink.accept(firstChoiceApplicant);
              sink.accept(secondChoiceApplicant);
              return null;
            })
        .when(repository)
        .findRows(
            org.mockito.ArgumentMatchers.eq(query),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.eq(0),
            org.mockito.ArgumentMatchers.anyBoolean(),
            org.mockito.ArgumentMatchers.anyBoolean());
    var id = UUID.randomUUID();
    service.prepare(AdmissionsReportCode.APPLICATION_DEMAND, query, snapshots, id);
    org.mockito.Mockito.verify(snapshots)
        .complete(
            org.mockito.ArgumentMatchers.eq(id),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.eq(2L),
            org.mockito.ArgumentMatchers.eq(1L),
            org.mockito.ArgumentMatchers.eq(false));
  }

  private static zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence
          .AdmissionsPaymentReceivedRow
      payment(UUID applicationId, String amount, String currency, String base) {
    return new zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence
        .AdmissionsPaymentReceivedRow(
        UUID.randomUUID(),
        "PAY-" + amount,
        Instant.parse("2026-08-01T22:30:00Z"),
        new BigDecimal(amount),
        currency,
        base == null ? null : new BigDecimal(base),
        "USD",
        applicationId,
        "APP-001",
        "Tariro Moyo",
        "AUG-2026",
        "UNDERGRAD",
        "LOCAL",
        "FEMALE",
        currency.equals("USD") ? "HCS" : null,
        "Computer Science",
        currency.equals("USD") ? "Faculty of Science" : null);
  }

  @Test
  void paymentsReceivedListsConfirmedPaymentsWithCurrencyTotals() {
    var application = UUID.randomUUID();
    var query =
        AdmissionsPipelineReportQuery.empty()
            .paidBetween(java.time.LocalDate.of(2026, 8, 1), java.time.LocalDate.of(2026, 8, 2));
    when(repository.findPayments(query))
        .thenReturn(
            List.of(
                payment(application, "20", "USD", "20"),
                payment(application, "5.5", "USD", "5.5"),
                payment(UUID.randomUUID(), "1000", "ZWG", null)));

    var report = service.generate(AdmissionsReportCode.PAYMENTS_RECEIVED, query);

    assertThat(report.metrics())
        .containsExactly(
            new AdmissionsOperationalReport.Metric("Payments", "3"),
            new AdmissionsOperationalReport.Metric("Applications", "2"),
            new AdmissionsOperationalReport.Metric("Total received", "USD 25.50 · ZWG 1,000.00"),
            new AdmissionsOperationalReport.Metric("Total (base currency)", "USD 25.50"));
    // Paid dates are shown in Harare time: 22:30 UTC is 00:30 the next day.
    assertThat(report.rows().getFirst())
        .containsExactly(
            "2026-08-02 00:30",
            "PAY-20",
            "APP-001",
            "Tariro Moyo",
            "AUG-2026",
            "UNDERGRAD",
            "LOCAL",
            "HCS · Computer Science",
            "Faculty of Science",
            "20.00",
            "USD",
            "20.00");
    assertThat(report.rows().get(2).subList(7, 12))
        .containsExactly("Not recorded", "Not recorded", "1000.00", "ZWG", "");
    assertThat(report.columns()).hasSize(12);
    assertThat(report.notes()).containsExactly(AdmissionsOperationalReportService.PAYMENT_NOTE);
    assertThat(AdmissionsOperationalReportService.totals(java.util.Map.of())).isEqualTo("0.00");
    when(repository.findPayments(AdmissionsPipelineReportQuery.empty())).thenReturn(List.of());
    assertThat(
            service
                .generate(
                    AdmissionsReportCode.PAYMENTS_RECEIVED, AdmissionsPipelineReportQuery.empty())
                .metrics())
        .contains(new AdmissionsOperationalReport.Metric("Total received", "0.00"));
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class,
        () ->
            AdmissionsPipelineReportQuery.empty()
                .paidBetween(
                    java.time.LocalDate.of(2026, 8, 2), java.time.LocalDate.of(2026, 8, 1)));
  }

  @Test
  void streamsPaymentsInSmallBatchesAndCountsApplications() {
    var snapshots =
        mock(
            zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence
                .AdmissionsReportSnapshots.class);
    var query = AdmissionsPipelineReportQuery.empty();
    var application = UUID.randomUUID();
    org.mockito.Mockito.doAnswer(
            invocation -> {
              java.util.function.Consumer<
                      zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence
                          .AdmissionsPaymentReceivedRow>
                  sink = invocation.getArgument(1);
              for (int i = 0; i < 103; i++) sink.accept(payment(application, "10", "USD", "10"));
              return null;
            })
        .when(repository)
        .findPayments(
            org.mockito.ArgumentMatchers.eq(query),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.eq(0));
    var id = UUID.randomUUID();
    var family = AdmissionsReportCode.PAYMENTS_RECEIVED;
    service.prepare(family, query, snapshots, id);
    org.mockito.Mockito.verify(snapshots)
        .add(
            org.mockito.ArgumentMatchers.eq(id),
            org.mockito.ArgumentMatchers.eq(family),
            org.mockito.ArgumentMatchers.argThat(list -> list.size() == 100));
    org.mockito.Mockito.verify(snapshots)
        .add(
            org.mockito.ArgumentMatchers.eq(id),
            org.mockito.ArgumentMatchers.eq(family),
            org.mockito.ArgumentMatchers.argThat(list -> list.size() == 3));
    org.mockito.Mockito.verify(snapshots)
        .complete(
            org.mockito.ArgumentMatchers.eq(id),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.eq(1L),
            org.mockito.ArgumentMatchers.eq(0L),
            org.mockito.ArgumentMatchers.eq(false));
  }

  @Test
  void streamsIntakeMovementsInSmallBatches() {
    var snapshots =
        mock(
            zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence
                .AdmissionsReportSnapshots.class);
    var movement =
        new AdmissionsIntakeMovementRow(
            UUID.randomUUID(),
            "A",
            "B",
            "C",
            "ACCEPTED",
            UUID.randomUUID(),
            "FROM",
            "From",
            UUID.randomUUID(),
            "TO",
            "To",
            UUID.randomUUID(),
            Instant.EPOCH,
            "Moved");
    var query = AdmissionsPipelineReportQuery.empty();
    var id = UUID.randomUUID();
    var family = AdmissionsReportCode.INTAKE_MOVEMENTS;
    org.mockito.Mockito.doAnswer(
            invocation -> {
              java.util.function.Consumer<AdmissionsIntakeMovementRow> sink =
                  invocation.getArgument(1);
              for (int i = 0; i < 106; i++) sink.accept(movement);
              return null;
            })
        .when(repository)
        .findIntakeMovements(
            org.mockito.ArgumentMatchers.eq(query),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.eq(0));
    service.prepare(family, query, snapshots, id);
    org.mockito.Mockito.verify(snapshots)
        .add(
            org.mockito.ArgumentMatchers.eq(id),
            org.mockito.ArgumentMatchers.eq(family),
            org.mockito.ArgumentMatchers.argThat(list -> list.size() == 100));
    org.mockito.Mockito.verify(snapshots)
        .add(
            org.mockito.ArgumentMatchers.eq(id),
            org.mockito.ArgumentMatchers.eq(family),
            org.mockito.ArgumentMatchers.argThat(list -> list.size() == 6));
  }
}
