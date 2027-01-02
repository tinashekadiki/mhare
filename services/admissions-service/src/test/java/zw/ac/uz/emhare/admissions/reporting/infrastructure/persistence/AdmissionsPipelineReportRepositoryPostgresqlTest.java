package zw.ac.uz.emhare.admissions.reporting.infrastructure.persistence;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import zw.ac.uz.emhare.admissions.reporting.api.controller.AdmissionsReportController;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExport;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExportFormat;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsOperationalReport;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsOperationalReport.Column;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsOperationalReportExportService;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsOperationalReportService;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsPipelineReportQuery;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsReportCatalogueService;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsReportCode;

/** PostgreSQL contract coverage for ADM-RPT-001 projections. @author Tinashe K */
@Testcontainers
class AdmissionsPipelineReportRepositoryPostgresqlTest {

  @Container
  private static final PostgreSQLContainer POSTGRESQL =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))
          .withDatabaseName("emhare_admissions_reports")
          .withUsername("emhare_service")
          .withPassword("emhare_test_password");

  private JdbcTemplate jdbcTemplate;
  private AdmissionsPipelineReportRepository repository;
  private AdmissionsOperationalReportRepository operationalRepository;

  @BeforeAll
  static void migrateDatabase() {
    Flyway.configure()
        .dataSource(POSTGRESQL.getJdbcUrl(), POSTGRESQL.getUsername(), POSTGRESQL.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();
  }

  @BeforeEach
  void createRepositoryAndClearFixtures() {
    DriverManagerDataSource dataSource =
        new DriverManagerDataSource(
            POSTGRESQL.getJdbcUrl(), POSTGRESQL.getUsername(), POSTGRESQL.getPassword());
    jdbcTemplate = new JdbcTemplate(dataSource);
    jdbcTemplate.update("DELETE FROM applications_aud");
    jdbcTemplate.update("DELETE FROM revinfo");
    jdbcTemplate.update("DELETE FROM application_payment_references");
    jdbcTemplate.update("DELETE FROM application_programme_choices");
    jdbcTemplate.update("DELETE FROM applicant_school_attendance");
    jdbcTemplate.update("DELETE FROM applications");
    repository = new AdmissionsPipelineReportRepository(jdbcTemplate);
    operationalRepository = new AdmissionsOperationalReportRepository(jdbcTemplate);
  }

  @Test
  void projections_shouldReadCurrentApplicationsAndApplyProgrammeAndDemographicFilters() {
    UUID intakeId = UUID.randomUUID();
    UUID applicationTypeId =
        jdbcTemplate.queryForObject(
            "SELECT id FROM application_types WHERE code = 'UNDERGRAD'", UUID.class);
    UUID localApplicantId = insertApplicant("LOCAL", "FEMALE", "Local");
    UUID internationalApplicantId = insertApplicant("INTERNATIONAL", "MALE", "International");
    UUID localApplicationId =
        insertApplication(localApplicantId, applicationTypeId, intakeId, "APP-LOCAL");
    UUID internationalApplicationId =
        insertApplication(
            internationalApplicantId, applicationTypeId, intakeId, "APP-INTERNATIONAL");
    UUID accountingProgrammeId = UUID.randomUUID();
    UUID computerScienceProgrammeId = UUID.randomUUID();
    insertChoice(localApplicationId, accountingProgrammeId, 1, "HACC", "Bachelor of Accountancy");
    insertChoice(
        localApplicationId, computerScienceProgrammeId, 2, "HCS", "Bachelor of Computer Science");
    insertChoice(
        internationalApplicationId,
        computerScienceProgrammeId,
        1,
        "HCS",
        "Bachelor of Computer Science");
    jdbcTemplate.update("UPDATE applications SET status = 'UNDER_REVIEW'");

    List<AdmissionsPipelineReportRow> allRows =
        repository.findReportRows(AdmissionsPipelineReportQuery.empty());
    List<AdmissionsPipelineReportRow> localComputerScience =
        repository.findReportRows(
            AdmissionsPipelineReportQuery.of(
                intakeId, computerScienceProgrammeId, applicationTypeId, "local", "female"));

    var dashboard =
        repository.dashboard(AdmissionsPipelineReportQuery.empty(), java.time.Instant.EPOCH);
    assertEquals(2, dashboard.totalApplications());
    assertEquals(2, dashboard.totalApplicants());
    // ADR-0037: Computer Science is a 1st choice once, so it has one applicant.
    assertEquals(
        1,
        dashboard.programmeStatistics().stream()
            .filter(statistic -> statistic.programmeId().equals(computerScienceProgrammeId))
            .findFirst()
            .orElseThrow()
            .applicants());
    assertEquals(2, dashboard.programmeStatistics().getFirst().choices());
    assertEquals(2, dashboard.intakeStatistics().getFirst().applications());
    assertEquals(2, dashboard.rankedChoiceCounts().size());
    assertEquals(0, dashboard.filterOptions().programmes().size());
    assertEquals(
        1,
        repository
            .dashboard(
                AdmissionsPipelineReportQuery.of(
                    intakeId, computerScienceProgrammeId, applicationTypeId, "local", "female"),
                java.time.Instant.EPOCH)
            .totalApplications());
    for (String resource :
        List.of("intakes", "applicationTypes", "categories", "genders", "programmes"))
      assertEquals(1, repository.options(resource, java.util.Map.of("size", "1")).items().size());
    var result =
        repository.options(
            "programmes",
            java.util.Map.of("size", "1", "page", "1", "intakeId", intakeId.toString()));
    assertEquals(2, result.totalElements());
    assertEquals("HCS", result.items().getFirst().code());
    assertEquals(
        1,
        repository
            .options(
                "programmes",
                java.util.Map.of(
                    "search", "computer", "ids", computerScienceProgrammeId.toString()))
            .totalElements());
    assertEquals(
        0, repository.options("programmes", java.util.Map.of("search", "%")).totalElements());
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class, () -> repository.options("invalid", java.util.Map.of()));
    assertEquals(3, allRows.size());
    assertEquals(1, localComputerScience.size());
    assertEquals(localApplicationId, localComputerScience.getFirst().applicationId());
    assertEquals(2, localComputerScience.getFirst().choiceRank());
    assertEquals(1, repository.findFilterOptions().intakes().size());
    assertEquals(2, repository.findFilterOptions().programmes().size());
    assertEquals(
        List.of("INTERNATIONAL", "LOCAL"),
        repository.findFilterOptions().categories().stream().map(option -> option.code()).toList());
  }

  @Test
  void
      detailedExport_shouldReturnOneApplicationRowAndKeepAllRankedChoicesWhenFilteringByProgramme() {
    UUID intakeId = UUID.randomUUID();
    UUID applicationTypeId =
        jdbcTemplate.queryForObject(
            "SELECT id FROM application_types WHERE code = 'UNDERGRAD'", UUID.class);
    UUID applicantId = insertApplicant("LOCAL", "FEMALE", "Jane");
    UUID applicationId = insertApplication(applicantId, applicationTypeId, intakeId, "APP-DETAIL");
    UUID draftApplicantId = insertApplicant("LOCAL", "FEMALE", "Draft");
    UUID draftApplicationId =
        insertApplication(draftApplicantId, applicationTypeId, intakeId, "APP-DRAFT");
    UUID accountingProgrammeId = UUID.randomUUID();
    UUID computerScienceProgrammeId = UUID.randomUUID();
    insertChoice(applicationId, accountingProgrammeId, 1, "HACC", "Bachelor of Accountancy");
    insertChoice(
        applicationId, computerScienceProgrammeId, 2, "HCS", "Bachelor of Computer Science");
    jdbcTemplate.update(
        """
UPDATE applications
   SET status = 'UNDER_REVIEW', submitted_at = TIMESTAMPTZ '2026-08-13 10:15:00Z',
       payment_confirmed_at = TIMESTAMPTZ '2026-08-13 09:00:00Z', calculated_total_points = 14
 WHERE id = ?
""",
        applicationId);

    List<AdmissionsDetailedExportRow> rows =
        repository.findDetailedExportRows(
            AdmissionsPipelineReportQuery.of(
                intakeId, computerScienceProgrammeId, applicationTypeId, "local", "female"));

    assertEquals(1, rows.size());
    AdmissionsDetailedExportRow row = rows.getFirst();
    assertEquals(applicationId, row.applicationId());
    assertEquals("UNDER_REVIEW", row.applicationStatus());
    assertEquals("PAID", row.paymentStatus());
    assertEquals("Jane Applicant", row.applicantName());
    assertEquals(
        "1. HACC - Bachelor of Accountancy | 2. HCS - Bachelor of Computer Science",
        row.programmeChoices());

    AdmissionsDetailedExportRow draftRow =
        repository.findDetailedExportRows(AdmissionsPipelineReportQuery.empty()).stream()
            .filter(item -> draftApplicationId.equals(item.applicationId()))
            .findFirst()
            .orElseThrow();
    assertEquals(null, draftRow.submittedAt());
    assertEquals("", draftRow.programmeChoices());
  }

  @Test
  void detailedRegisterRetainsEachSittingGradeMarkAndAwardWithoutMultiplyingChoices()
      throws Exception {
    var type =
        jdbcTemplate.queryForObject(
            "select id from application_types where code='UNDERGRAD'", UUID.class);
    var applicant = insertApplicant("LOCAL", "FEMALE", "Tariro");
    var application = insertApplication(applicant, type, UUID.randomUUID(), "APP-RESULT");
    var another = insertApplication(applicant, type, UUID.randomUUID(), "APP-OTHER");
    var programme = UUID.randomUUID();
    insertChoice(application, programme, 1, "HCS", "Computing");
    insertChoice(application, UUID.randomUUID(), 2, "HACC", "Accounting");
    try {
      var first = sitting(application, "O_LEVEL", 2019, null, null);
      result(first, "English", "B", 70.0);
      result(first, "Mathematics", "C", null);
      result(sitting(application, "O_LEVEL", 2020, null, null), "Mathematics", "A", null);
      result(sitting(application, "A_LEVEL", 2022, null, null), "Physics", "B", 72.5);
      result(
          sitting(application, "DIPLOMA", 2023, "DIPLOMA", "Business Studies"),
          "Accounting",
          "A",
          82.5);
      result(sitting(application, "DEGREE", 2024, "DEGREE", "Computing"), "Programming", "F", 0.0);
      sitting(application, "DEGREE", 2025, "MASTERS", "Information Systems");
      result(sitting(another, "A_LEVEL", 2022, null, null), "Excluded subject", "C", null);
      result(first, "Deleted subject", "A", null);
      jdbcTemplate.update(
          "update applicant_qualification_results set deleted_at=now() where"
              + " subject_name_snapshot='Deleted subject'");
      var deleted = sitting(application, "OTHER", 2025, "CERTIFICATE", "Deleted certificate");
      jdbcTemplate.update(
          "update applicant_qualification_sittings set deleted_at=now() where id=?", deleted);
      var query = AdmissionsPipelineReportQuery.of(null, programme, null, null, null);
      var export =
          new zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExportService(
              repository, java.time.Clock.systemUTC(), java.util.Optional.empty());
      var bytes =
          export
              .export(
                  query,
                  zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExportFormat
                      .PDF)
              .content();
      try (var document = org.apache.pdfbox.Loader.loadPDF(bytes)) {
        var text = new org.apache.pdfbox.text.PDFTextStripper().getText(document);
        org.assertj.core.api.Assertions.assertThat(text)
            .contains(
                "O Level",
                "A Level",
                "Other qualifications",
                "2019",
                "2020",
                "Mathematics C",
                "Mathematics A",
                "English B (70)",
                "Physics B (72.5)",
                "Accounting A (82.5)",
                "Programming F (0)",
                "Masters",
                "Information Systems",
                "HCS",
                "HACC",
                "August 2026")
            .doesNotContain("Deleted", "Excluded subject", "null", "Contact:", "Payment:");
        assertEquals(1, text.split("APP-RESULT", -1).length - 1);
        assertEquals(1, text.split("1\\. HCS", -1).length - 1);
        assertEquals(1, text.split("2\\. HACC", -1).length - 1);
      }
    } finally {
      jdbcTemplate.update(
          "delete from applicant_qualification_results where qualification_sitting_id in (select id"
              + " from applicant_qualification_sittings where application_id in (?,?))",
          application,
          another);
      jdbcTemplate.update(
          "delete from applicant_qualification_sittings where application_id in (?,?)",
          application,
          another);
    }
  }

  private UUID sitting(UUID application, String level, int year, String award, String title) {
    var id = UUID.randomUUID();
    jdbcTemplate.update(
        """
insert into applicant_qualification_sittings
(id,application_id,level,year_written,award_type_code,qualification_name,institution_name,created_at,updated_at,version)
values (?,?,?,?,?,?,'Example College',now(),now(),0)
""",
        id,
        application,
        level,
        year,
        award,
        title);
    return id;
  }

  private void result(UUID sitting, String subject, String grade, Double mark) {
    jdbcTemplate.update(
        """
insert into applicant_qualification_results
(id,qualification_sitting_id,subject_name_snapshot,grade,mark,result_status,created_at,updated_at,version)
values(gen_random_uuid(),?,?,?,?,'CAPTURED',now(),now(),0)
""",
        sitting,
        subject,
        grade,
        mark);
  }

  @Test
  void operationalProjection_shouldExposeCanonicalApplicantChoiceAndWorkflowEvidence() {
    UUID intakeId = UUID.randomUUID();
    UUID applicationTypeId =
        jdbcTemplate.queryForObject(
            "SELECT id FROM application_types WHERE code = 'UNDERGRAD'", UUID.class);
    UUID applicantId = insertApplicant("LOCAL", "FEMALE", "Report");
    jdbcTemplate.update(
        "UPDATE applicants SET disability_status_code = 'VISUAL_IMPAIRMENT', sponsor_type_code ="
            + " 'PRIVATE', staff_dependant = true WHERE id = ?",
        applicantId);
    UUID applicationId =
        insertApplication(applicantId, applicationTypeId, intakeId, "APP-OPERATIONAL");
    UUID programmeId = UUID.randomUUID();
    insertChoice(applicationId, programmeId, 1, "HCS", "Bachelor of Computer Science");

    for (String school : List.of("Hill School", "East School", "East School")) {
      jdbcTemplate.update(
          """
          INSERT INTO applicant_school_attendance
            (id,application_id,school_name,country_code,started_on,created_at,updated_at,version)
          VALUES (gen_random_uuid(), ?, ?, 'ZW', date '2010-01-01', now(), now(), 0)
          """,
          applicationId,
          school);
    }
    List<AdmissionsOperationalReportRow> rows =
        operationalRepository.findRows(
            AdmissionsPipelineReportQuery.of(
                intakeId, programmeId, applicationTypeId, "local", "female"));

    assertEquals(1, rows.size());
    AdmissionsOperationalReportRow row = rows.getFirst();
    assertEquals(applicationId, row.applicationId());
    assertEquals("VISUAL_IMPAIRMENT", row.disabilityStatusCode());
    assertEquals("PRIVATE", row.sponsorTypeCode());
    assertEquals(Boolean.TRUE, row.staffDependant());
    assertEquals(List.of("East School (ZW)", "Hill School (ZW)"), row.schoolsAttended());
    assertEquals("HCS", row.programmeCode());
    assertEquals(1, row.choiceRank());
  }

  @Test
  void intakeMovementProjection_shouldReconstructBeforeAndAfterIntakesAndApplyEveryFilter() {
    UUID previousIntakeId = UUID.randomUUID();
    UUID newIntakeId = UUID.randomUUID();
    UUID applicationTypeId =
        jdbcTemplate.queryForObject(
            "SELECT id FROM application_types WHERE code = 'UNDERGRAD'", UUID.class);
    UUID applicantId = insertApplicant("LOCAL", "FEMALE", "Moved");
    UUID applicationId =
        insertApplication(applicantId, applicationTypeId, previousIntakeId, "APP-MOVED");
    UUID programmeId = UUID.randomUUID();
    insertChoice(applicationId, programmeId, 1, "HCS", "Bachelor of Computer Science");
    jdbcTemplate.update(
        """
UPDATE applications
   SET intake_id = ?, intake_code = 'AUG-2026', intake_name = 'August 2026', status = 'ACCEPTED'
 WHERE id = ?
""",
        newIntakeId,
        applicationId);
    UUID actor = UUID.randomUUID();
    Integer firstRevision =
        jdbcTemplate.queryForObject(
            """
            INSERT INTO revinfo (revtstmp, actor_user_id, reason)
            VALUES (1786694400000, ?, 'Initial intake') RETURNING rev
            """,
            Integer.class,
            actor);
    Integer secondRevision =
        jdbcTemplate.queryForObject(
            """
            INSERT INTO revinfo (revtstmp, actor_user_id, reason)
            VALUES (1786780800000, ?, 'Approved intake movement') RETURNING rev
            """,
            Integer.class,
            actor);
    jdbcTemplate.update(
        """
        INSERT INTO applications_aud (id, rev, revtype, intake_id, intake_code, intake_name)
        VALUES (?, ?, 0, ?, 'JAN-2026', 'January 2026'),
               (?, ?, 1, ?, 'AUG-2026', 'August 2026')
        """,
        applicationId,
        firstRevision,
        previousIntakeId,
        applicationId,
        secondRevision,
        newIntakeId);

    List<AdmissionsIntakeMovementRow> movements =
        operationalRepository.findIntakeMovements(
            AdmissionsPipelineReportQuery.of(
                newIntakeId, programmeId, applicationTypeId, "local", "female"));

    assertEquals(1, movements.size());
    AdmissionsIntakeMovementRow movement = movements.getFirst();
    assertEquals("JAN-2026", movement.previousIntakeCode());
    assertEquals("AUG-2026", movement.newIntakeCode());
    assertEquals("ACCEPTED", movement.applicationStatus());
    assertEquals(actor, movement.changedByUserId());
    assertEquals("Approved intake movement", movement.reason());
  }

  private void insertPayment(
      UUID applicationId, String status, String paidAt, String amount, String currency) {
    jdbcTemplate.update(
        """
INSERT INTO application_payment_references (
    id, application_id, reference, amount_due, currency_code, base_amount_due, status,
    required_for_submission, created_at, updated_at, version, rating_status, paid_at
) VALUES (?, ?, ?, ?, ?, ?, ?, true, now(), now(), 0, 'RATED', ?::timestamptz)
""",
        UUID.randomUUID(),
        applicationId,
        "PAY-" + applicationId.toString().substring(0, 8),
        new java.math.BigDecimal(amount),
        currency,
        new java.math.BigDecimal(amount),
        status,
        paidAt);
  }

  @Test
  void paymentsReceivedListsOnlyPaidReferencesWithinHarareDatesAndFirstChoiceScope() {
    var type =
        jdbcTemplate.queryForObject(
            "select id from application_types where code='UNDERGRAD'", UUID.class);
    var intake = UUID.randomUUID();
    var law = UUID.randomUUID();
    var computing = UUID.randomUUID();
    var lawApplicant =
        insertApplication(insertApplicant("LOCAL", "FEMALE", "Rudo"), type, intake, "PAY1");
    insertChoice(lawApplicant, law, 1, "LAW", "Law");
    insertChoice(lawApplicant, computing, 2, "HCS", "Computing");
    // 22:30 UTC on 31 July is 00:30 on 1 August in Harare.
    insertPayment(lawApplicant, "PAID", "2026-07-31T22:30:00Z", "20.00", "USD");
    var computingApplicant =
        insertApplication(insertApplicant("LOCAL", "MALE", "Tapiwa"), type, intake, "PAY2");
    insertChoice(computingApplicant, computing, 1, "HCS", "Computing");
    insertPayment(computingApplicant, "PAID", "2026-08-05T08:00:00Z", "400.00", "ZWG");
    var pending =
        insertApplication(insertApplicant("LOCAL", "MALE", "Nyasha"), type, intake, "PAY3");
    insertPayment(pending, "PENDING", null, "20.00", "USD");

    var all = operationalRepository.findPayments(AdmissionsPipelineReportQuery.empty());
    assertEquals(2, all.size());
    assertEquals("ZWG", all.getFirst().currencyCode());
    assertEquals("Rudo Applicant", all.get(1).applicantName());
    assertEquals("LAW", all.get(1).programmeCode());

    var firstOfAugust =
        AdmissionsPipelineReportQuery.empty()
            .paidBetween(java.time.LocalDate.of(2026, 8, 1), java.time.LocalDate.of(2026, 8, 1));
    assertEquals(
        List.of("LAW"),
        operationalRepository.findPayments(firstOfAugust).stream()
            .map(AdmissionsPaymentReceivedRow::programmeCode)
            .toList());
    // Computing is only Rudo's 2nd choice, so only Tapiwa's payment is attributed to it.
    assertEquals(
        List.of("HCS"),
        operationalRepository
            .findPayments(AdmissionsPipelineReportQuery.of(intake, computing, type, null, null))
            .stream()
            .map(AdmissionsPaymentReceivedRow::programmeCode)
            .toList());
    assertEquals(
        1,
        operationalRepository
            .findPayments(AdmissionsPipelineReportQuery.of(null, null, null, "LOCAL", "female"))
            .size());

    var service =
        new AdmissionsOperationalReportService(
            operationalRepository, new AdmissionsReportCatalogueService(), null, Clock.systemUTC());
    var report =
        service.generate(
            AdmissionsReportCode.PAYMENTS_RECEIVED, AdmissionsPipelineReportQuery.empty());
    assertEquals(
        "USD 20.00 · ZWG 400.00",
        report.metrics().stream()
            .filter(metric -> metric.label().equals("Total received"))
            .findFirst()
            .orElseThrow()
            .value());
  }

  private UUID insertApplicant(String categoryCode, String genderCode, String namePrefix) {
    UUID applicantId = UUID.randomUUID();
    jdbcTemplate.update(
        """
        INSERT INTO applicants (
            id, user_id, applicant_number, applicant_category_code, first_name, last_name,
            gender_code, primary_email, created_at, updated_at, version
        ) VALUES (?, ?, ?, ?, ?, 'Applicant', ?, ?, now(), now(), 0)
        """,
        applicantId,
        UUID.randomUUID(),
        "A" + applicantId.toString().substring(0, 6),
        categoryCode,
        namePrefix,
        genderCode,
        applicantId + "@example.test");
    return applicantId;
  }

  private UUID insertApplication(
      UUID applicantId, UUID applicationTypeId, UUID intakeId, String numberPrefix) {
    UUID applicationId = UUID.randomUUID();
    jdbcTemplate.update(
        """
        INSERT INTO applications (
            id, applicant_id, application_type_id, application_number, payment_required,
            application_fee_policy_status, status, created_at, updated_at, version,
            intake_id, intake_code, intake_name,
            intake_starts_on, intake_ends_on, maximum_programme_choices,
            official_first_name, official_last_name
        ) VALUES (?, ?, ?, ?, true, 'LEGACY_UNSNAPSHOTTED', 'DRAFT', now(), now(), 0,
                  ?, 'AUG-2026', 'August 2026',
                  DATE '2026-08-01', DATE '2026-08-31', 3,
                  'Test', 'Applicant')
        """,
        applicationId,
        applicantId,
        applicationTypeId,
        numberPrefix + '-' + applicationId.toString().substring(0, 6),
        intakeId);
    return applicationId;
  }

  private void insertChoice(
      UUID applicationId, UUID programmeId, int rank, String code, String name) {
    jdbcTemplate.update(
        """
INSERT INTO application_programme_choices (
    id, application_id, programme_id, choice_rank, choice_status,
    created_at, updated_at, version, programme_code, programme_name,
    owning_academic_unit_name, catalogue_snapshot_status
) VALUES (?, ?, ?, ?, 'PENDING', now(), now(), 0, ?, ?, 'Faculty of Business', 'LEGACY_UNRESOLVED')
""",
        UUID.randomUUID(),
        applicationId,
        programmeId,
        rank,
        code,
        name);
  }

  @Test
  void registerScopesStatusAndUnitToTheSameRankedChoiceAcrossExports() throws Exception {
    var type =
        jdbcTemplate.queryForObject(
            "select id from application_types where code='UNDERGRAD'", UUID.class);
    var intake = UUID.randomUUID();
    var parent = UUID.randomUUID();
    var child = UUID.randomUUID();
    var programme = UUID.randomUUID();
    var law = UUID.randomUUID();
    for (int i = 0; i < 3; i++) {
      var app =
          insertApplication(
              insertApplicant("LOCAL", "FEMALE", "Student" + i), type, intake, "REF" + i);
      insertChoice(app, law, 1, "LAW", "Law");
      if (i < 2) insertChoice(app, programme, 2, "HCS", "Computing");
      jdbcTemplate.update(
          "update application_programme_choices set owning_academic_unit_id=? where application_id=? and programme_id=?",
          child,
          app,
          programme);
      jdbcTemplate.update(
          "update application_programme_choices set owning_academic_unit_id=? where application_id=? and programme_id=?",
          UUID.randomUUID(),
          app,
          law);
      if (i != 1) jdbcTemplate.update("update applications set status='SUBMITTED' where id=?", app);
    }
    var scope =
        new AdmissionsPipelineReportQuery.AcademicUnitScope(
            List.of(parent), true, "Science", List.of(parent, child));
    var submitted = zw.ac.uz.emhare.admissions.domain.model.ApplicationStatus.SUBMITTED;
    var query = AdmissionsPipelineReportQuery.empty().forRegister(scope, submitted);
    var service =
        new AdmissionsOperationalReportService(
            operationalRepository, new AdmissionsReportCatalogueService(), null, Clock.systemUTC());
    var report = service.generate(AdmissionsReportCode.APPLICANT_REGISTERS, query);
    assertEquals("1", report.metrics().getFirst().value());
    assertEquals(1, report.rows().size());
    assertTrue(report.rows().getFirst().getFirst().startsWith("REF0"));
    assertEquals("1. LAW | 2. HCS", report.rows().getFirst().get(5));
    assertEquals(1, repository.findDetailedExportRows(query).size());
    assertEquals(2, repository.options("statuses", java.util.Map.of()).totalElements());
    assertEquals(
        "HCS",
        repository.options("programmes", java.util.Map.of(), scope).items().getFirst().code());
    assertEquals(1, repository.options("programmes", java.util.Map.of(), scope).totalElements());
    assertEquals(
        2,
        service
            .generate(
                AdmissionsReportCode.APPLICANT_REGISTERS,
                AdmissionsPipelineReportQuery.empty().forRegister(scope, null))
            .rows()
            .size());
    assertEquals(
        2,
        service
            .generate(
                AdmissionsReportCode.APPLICANT_REGISTERS,
                AdmissionsPipelineReportQuery.empty().forRegister(null, submitted))
            .rows()
            .size());
    assertEquals(
        1,
        repository
            .findDetailedExportRows(
                AdmissionsPipelineReportQuery.of(null, programme, null, null, null)
                    .forRegister(scope, submitted))
            .size());
    var mismatched =
        AdmissionsPipelineReportQuery.of(null, law, null, null, null).forRegister(scope, submitted);
    assertTrue(operationalRepository.findRows(mismatched).isEmpty());
    assertTrue(repository.findDetailedExportRows(mismatched).isEmpty());
    var exports =
        new AdmissionsOperationalReportExportService(
            service, Clock.systemUTC(), repository, Optional.empty());
    try (var doc =
            Loader.loadPDF(
                exports.render(report, AdmissionsDetailedExportFormat.PDF, query).content());
        var sheet =
            new XSSFWorkbook(
                new ByteArrayInputStream(
                    exports
                        .render(report, AdmissionsDetailedExportFormat.XLSX, query)
                        .content()))) {
      var text = new PDFTextStripper().getText(doc);
      assertTrue(text.contains("Science") && text.contains("Submitted"), text);
      assertEquals(
          sheet.getSheetAt(0).getPaneInformation().getHorizontalSplitPosition(),
          sheet.getSheetAt(0).getLastRowNum());
    }
  }

  @Test
  void fourteenApplicationsProduceFourteenRowsAcrossStatusesAndProgrammeChoices() throws Exception {
    var type =
        jdbcTemplate.queryForObject(
            "SELECT id FROM application_types WHERE code='UNDERGRAD'", UUID.class);
    var intake = UUID.randomUUID();
    for (int index = 0; index < 14; index++) {
      var applicant = insertApplicant("LOCAL", "FEMALE", "Same Name");
      var application = insertApplication(applicant, type, intake, "R" + index);
      if (index < 7) {
        insertChoice(application, UUID.randomUUID(), 2, "LAW", "Law");
        insertChoice(application, UUID.randomUUID(), 1, "HCS", "Computing");
        jdbcTemplate.update("UPDATE applications SET status='SUBMITTED' WHERE id=?", application);
      }
    }
    var service =
        new AdmissionsOperationalReportService(
            operationalRepository, new AdmissionsReportCatalogueService(), null, Clock.systemUTC());
    var code = AdmissionsReportCode.APPLICANT_REGISTERS;
    var query = AdmissionsPipelineReportQuery.empty();
    var report = service.generate(code, query);
    assertEquals(14, report.rows().size());
    assertEquals(14, report.rows().stream().map(List::getFirst).distinct().count());
    assertEquals(7, report.rows().stream().filter(row -> row.get(4).equals("DRAFT")).count());
    assertEquals(
        7, report.rows().stream().filter(row -> row.get(5).equals("1. HCS | 2. LAW")).count());
    assertTrue(report.notes().isEmpty());
    assertEquals("14", report.metrics().getFirst().value());

    var exports =
        new AdmissionsOperationalReportExportService(
            service, Clock.systemUTC(), repository, Optional.empty());
    var excel = exports.render(report, AdmissionsDetailedExportFormat.XLSX, query);
    var pdf = exports.render(report, AdmissionsDetailedExportFormat.PDF, query);
    try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(excel.content()));
        var document = Loader.loadPDF(pdf.content())) {
      var sheet = workbook.getSheetAt(0);
      assertEquals(
          14, sheet.getLastRowNum() - sheet.getPaneInformation().getHorizontalSplitPosition() + 1);
      var text = new PDFTextStripper().getText(document);
      for (int index = 0; index < report.rows().size(); index++) {
        var reference = report.rows().get(index).getFirst();
        assertEquals(
            reference,
            sheet
                .getRow(index + sheet.getPaneInformation().getHorizontalSplitPosition())
                .getCell(0)
                .getStringCellValue());
        assertEquals(1, text.split(reference, -1).length - 1, reference);
      }
    }
  }

  @Test
  void olderRegisterSnapshotsOmitInternalReferencesBeforeFilteringAndDownloading() {
    var jobs =
        new AdmissionsReportSnapshots(jdbcTemplate, new tools.jackson.databind.ObjectMapper());
    var code = AdmissionsReportCode.APPLICANT_REGISTERS;
    var job = jobs.create("officer", code, null);
    jobs.running(job.id());
    var layout =
        new AdmissionsOperationalReport(
            new AdmissionsReportCatalogueService().require(code),
            java.time.Instant.now(),
            List.of(),
            List.of(
                new Column("register", "Register"),
                new Column("applicationNumber", "Application"),
                new Column("applicantNumber", "Applicant number"),
                new Column("applicant", "Applicant"),
                new Column("status", "Current status")),
            List.of(),
            List.of(),
            List.of());
    jobs.add(
        job.id(),
        code,
        List.of(
            List.of("Applied", "APP-1", "A987654", "Example Person", "ACCEPTED"),
            List.of("Accepted", "APP-1", "A987654", "Example Person", "ACCEPTED")));
    jobs.complete(job.id(), layout, 1, 1, false);
    var page = jobs.page(job.id(), "officer", code, java.util.Map.of());
    assertEquals(
        List.of("applicationNumber", "applicant", "status"),
        page.columns().stream().map(Column::key).toList());
    assertEquals(1, page.totalElements());
    assertEquals(List.of("APP-1", "Example Person", "ACCEPTED"), page.rows().getFirst());
    assertEquals(
        0,
        jobs.page(job.id(), "officer", code, java.util.Map.of("search", "A987654"))
            .totalElements());
    assertEquals(
        1,
        jobs.page(job.id(), "officer", code, java.util.Map.of("filter.1", "Example"))
            .totalElements());
  }

  @Test
  void snapshotsRetainExactDistinctTotalsAndIsolateOwnerAndReport() {
    var query = AdmissionsPipelineReportQuery.empty();
    var jobs =
        new AdmissionsReportSnapshots(jdbcTemplate, new tools.jackson.databind.ObjectMapper());
    var student =
        org.mockito.Mockito.mock(
            zw.ac.uz.emhare.admissions.integration.StudentRecordsReportingClient.class);
    org.mockito.Mockito.when(student.outcomes(org.mockito.ArgumentMatchers.anyList()))
        .thenReturn(
            new zw.ac.uz.emhare.admissions.integration.StudentRecordsReportingClient
                .RegistrationOutcomeResult(true, List.of(), null));
    var service =
        new AdmissionsOperationalReportService(
            operationalRepository,
            new zw.ac.uz.emhare.admissions.reporting.application.AdmissionsReportCatalogueService(),
            student,
            java.time.Clock.systemUTC());
    UUID type =
        jdbcTemplate.queryForObject(
            "SELECT id FROM application_types WHERE code='UNDERGRAD'", UUID.class);
    var programmeId = UUID.randomUUID();
    var intake = UUID.randomUUID();
    for (int i = 0; i < 105; i++) {
      var applicant = insertApplicant("LOCAL", "FEMALE", "Person" + i);
      var application = insertApplication(applicant, type, intake, "REPT-" + i);
      insertChoice(application, programmeId, 1, "HCS", "Computing");
      if (i == 0) insertChoice(application, UUID.randomUUID(), 2, "LAW", "Law");
    }
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class, () -> operationalRepository.findRows(query));
    var tx =
        new org.springframework.transaction.support.TransactionTemplate(
            new org.springframework.jdbc.datasource.DataSourceTransactionManager(
                jdbcTemplate.getDataSource()));
    for (var code :
        zw.ac.uz.emhare.admissions.reporting.application.AdmissionsReportCode.values()) {
      var job = jobs.create("owner", code, null, query);
      jobs.running(job.id());
      tx.executeWithoutResult(status -> service.prepare(code, query, jobs, job.id()));
      assertEquals("SUCCEEDED", jobs.status(job.id(), "owner", code).state());
      assertEquals(query, jobs.status(job.id(), "owner", code).filters());
      org.junit.jupiter.api.Assertions.assertThrows(
          org.springframework.web.server.ResponseStatusException.class,
          () -> jobs.status(job.id(), "someone-else", code));
      var page =
          jobs.page(
              job.id(),
              "owner",
              code,
              java.util.Map.of("size", "2", "sort", "0", "direction", "desc"));
      org.junit.jupiter.api.Assertions.assertTrue(page.rows().size() <= 2);
      if (code.name().equals("EXECUTIVE_STATISTICS")) {
        org.mockito.Mockito.when(student.outcomes(org.mockito.ArgumentMatchers.anyList()))
            .thenReturn(
                new zw.ac.uz.emhare.admissions.integration.StudentRecordsReportingClient
                    .RegistrationOutcomeResult(false, List.of(), "Source unavailable"));
        var offline = jobs.create("owner", code, null);
        jobs.running(offline.id());
        tx.executeWithoutResult(status -> service.prepare(code, query, jobs, offline.id()));
        var withheld = jobs.page(offline.id(), "owner", code, java.util.Map.of());
        assertEquals("Unavailable", withheld.rows().getFirst().get(7));
        org.junit.jupiter.api.Assertions.assertTrue(
            withheld.notes().getLast().contains("withheld"));
      }
      if (code.name().equals("APPLICATION_DEMAND")) {
        assertEquals("105", page.metrics().getFirst().value());
        assertEquals(
            "105",
            jobs.page(job.id(), "owner", code, java.util.Map.of("sort", "4", "direction", "desc"))
                .rows()
                .getFirst()
                .get(2));
        assertEquals(105L, page.chart().getFirst().value());
      }
      if (code.name().equals("APPLICANT_REGISTERS")) {
        assertEquals(105L, page.totalElements());
        assertEquals("105", page.metrics().getFirst().value());
        assertEquals(2, page.metrics().size());
        var filtered =
            jobs.page(
                job.id(),
                "owner",
                code,
                java.util.Map.of(
                    "size",
                    "2",
                    "page",
                    "1",
                    "search",
                    "Person",
                    "filter.0",
                    "REPT-",
                    "sort",
                    "1"));
        assertEquals(2, filtered.rows().size());
        assertEquals(page.totalElements(), filtered.totalElements());
        org.junit.jupiter.api.Assertions.assertThrows(
            IllegalArgumentException.class,
            () -> jobs.page(job.id(), "owner", code, java.util.Map.of("sort", "99")));
      }
    }
  }

  @Test
  void fileAndFailedJobsAreRestrictedAndExpireWithTheirDetails() {
    var jobs =
        new AdmissionsReportSnapshots(jdbcTemplate, new tools.jackson.databind.ObjectMapper());
    var family =
        zw.ac.uz.emhare.admissions.reporting.application.AdmissionsReportCode.APPLICATION_DEMAND;
    for (var format :
        zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExportFormat.values()) {
      var detailed = jobs.create("me", family, "D_" + format.name());
      assertEquals("D_" + format.name(), jobs.status(detailed.id(), "me", family).format());
    }
    var id = jobs.create("me", family, "PDF").id();
    assertEquals(true, jobs.running(id));
    assertEquals(false, jobs.running(id));
    jobs.saveFile(
        id,
        new zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExport(
            new byte[] {4}, "application/pdf", "report.pdf"));
    assertEquals("report.pdf", jobs.file(id, "me", family).fileName());
    org.junit.jupiter.api.Assertions.assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () -> jobs.file(id, "not-me", family));
    org.junit.jupiter.api.Assertions.assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () ->
            jobs.file(
                id,
                "me",
                zw.ac.uz.emhare.admissions.reporting.application.AdmissionsReportCode
                    .EXECUTIVE_STATISTICS));
    var failed = jobs.create("me", family, null);
    jobs.fail(failed.id(), "Interrupted.");
    assertEquals("Interrupted.", jobs.status(failed.id(), "me", family).detail());
    jdbcTemplate.update(
        "update admissions_report_jobs set expires_at=now()-interval '1 minute' where id=?", id);
    jobs.prune();
    assertEquals(
        0,
        jdbcTemplate.queryForObject(
            "select count(*) from admissions_report_jobs where id=?", Integer.class, id));
  }

  @Test
  void taskHistoryLimitsOwnersAndPermissionsBeforeCountingSearchingAndPaging() {
    var storage =
        new AdmissionsReportSnapshots(jdbcTemplate, new tools.jackson.databind.ObjectMapper());
    var catalogue = new AdmissionsReportCatalogueService();
    var controller = new AdmissionsReportController(null, catalogue, storage, null);
    String owner = "staff-" + UUID.randomUUID();
    String read = "PERM_ADMISSIONS_REPORT_APPLICANT_REGISTERS_READ";
    var reader = new TestingAuthenticationToken(owner, null, read);
    var exporter =
        new TestingAuthenticationToken(owner, null, read, "PERM_ADMISSIONS_REPORT_EXPORT");
    var reviewer =
        new TestingAuthenticationToken(owner, null, "PERM_ADMISSIONS_APPLICATION_REVIEW");
    var family = AdmissionsReportCode.APPLICANT_REGISTERS;
    var filters =
        AdmissionsPipelineReportQuery.of(
            UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "local", "female");
    var report = storage.create(owner, family, null, filters);
    storage.running(report.id());
    assertEquals(filters, controller.status(reader, family, report.id()).getBody().filters());
    var file = storage.create(owner, family, "PDF");
    storage.running(file.id());
    storage.saveFile(
        file.id(), new AdmissionsDetailedExport(new byte[] {4}, "application/pdf", "A_100%.pdf"));
    var detailed = storage.create(owner, family, "D_CSV");
    storage.running(detailed.id());
    storage.saveFile(
        detailed.id(), new AdmissionsDetailedExport(new byte[] {9}, "text/csv", "full.csv"));
    var other = storage.create(owner, AdmissionsReportCode.APPLICATION_DEMAND, null);
    var expired = storage.create(owner, family, null);
    jdbcTemplate.update(
        "update admissions_report_jobs set expires_at=now()-interval '1 minute' where id=?",
        expired.id());
    var deleted = storage.create(owner, family, null);
    jdbcTemplate.update(
        "update admissions_report_jobs set deleted_at=now() where id=?", deleted.id());
    storage.create(owner + "-another", family, null);
    var onlySnapshot = controller.history(reader, 0, 10, "").getBody();
    assertEquals(1, onlySnapshot.totalElements());
    assertEquals(report.id(), onlySnapshot.items().getFirst().id());
    assertEquals(1, onlySnapshot.activeCount());
    assertThrows(AccessDeniedException.class, () -> controller.status(reader, family, file.id()));
    assertThrows(
        AccessDeniedException.class, () -> controller.status(exporter, family, detailed.id()));
    assertThrows(
        AccessDeniedException.class, () -> controller.download(exporter, family, detailed.id()));
    assertEquals("D_CSV", controller.status(reviewer, family, detailed.id()).getBody().format());
    assertArrayEquals(
        new byte[] {9}, controller.download(reviewer, family, detailed.id()).getBody());
    assertArrayEquals(new byte[] {4}, controller.download(exporter, family, file.id()).getBody());
    var exports = controller.history(exporter, 0, 1, "a_100%").getBody();
    assertEquals(1, exports.activeCount());
    assertEquals(1, exports.totalElements());
    assertEquals("A_100%.pdf", exports.items().getFirst().filename());
    assertEquals(
        file.id(), controller.history(exporter, 0, 1, "").getBody().items().getFirst().id());
    assertEquals(
        report.id(), controller.history(exporter, 1, 1, "").getBody().items().getFirst().id());
    assertEquals(0, controller.history(exporter, 0, 1, "A%").getBody().totalElements());
    var all = controller.history(reviewer, 0, 10, "").getBody();
    assertEquals(4, all.totalElements());
    assertEquals(2, all.activeCount());
    assertEquals(other.id(), all.items().getFirst().id());
    assertEquals(
        detailed.id(),
        controller.history(reviewer, 0, 10, "dETaiLed").getBody().items().getFirst().id());
    assertEquals(
        2, controller.history(reviewer, 0, 10, "status registers").getBody().totalElements());
    assertThrows(IllegalArgumentException.class, () -> controller.history(reviewer, 0, 101, ""));
    assertThrows(
        AccessDeniedException.class,
        () ->
            controller.history(
                new TestingAuthenticationToken(owner, null, "PERM_ADMISSIONS_REPORT_EXPORT"),
                0,
                10,
                ""));
  }
}
