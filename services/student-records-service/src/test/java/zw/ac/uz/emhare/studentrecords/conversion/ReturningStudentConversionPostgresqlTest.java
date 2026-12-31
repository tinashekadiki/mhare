package zw.ac.uz.emhare.studentrecords.conversion;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import zw.ac.uz.emhare.common.messaging.AcceptedOfferReadyForConversionEvent;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.studentrecords.conversion.api.controller.StudentConversionController;
import zw.ac.uz.emhare.studentrecords.lifecycle.api.controller.StudentLifecycleController;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationOverrideService;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationWindowAdministrationService;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.controller.RegistrationGovernanceController;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportType;
import zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence.RegistrationOperationalReportRepository;

/**
 * Exercises the immutable offer and enrolment relationships on a verified return. @author Tinashe K
 */
@Testcontainers
@SpringBootTest(
    properties = {
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "management.health.rabbit.enabled=false",
      "emhare.messaging.integration-enabled=false",
      "eureka.client.enabled=false"
    })
class ReturningStudentConversionPostgresqlTest {
  @Container
  static final PostgreSQLContainer postgres =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry p) {
    org.flywaydb.core.Flyway.configure()
        .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .load()
        .migrate();
    p.add("spring.datasource.url", postgres::getJdbcUrl);
    p.add("spring.datasource.username", postgres::getUsername);
    p.add("spring.datasource.password", postgres::getPassword);
  }

  @Autowired ReturningStudentReviewService review;
  @Autowired StudentConversionService conversions;
  @Autowired StudentSelfServiceService selfService;
  @Autowired zw.ac.uz.emhare.studentrecords.lifecycle.StudentLifecycleService lifecycle;
  @Autowired JdbcTemplate database;
  @Autowired zw.ac.uz.emhare.studentrecords.registration.StudentOperationsRegister operations;

  @Autowired
  zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence
          .ServiceRegistrationLookupRepository
      lookupRepository;

  @Test
  void filtersConfirmedServiceRegistrationsByPeriodAndIds() {
    var controller =
        new zw.ac.uz.emhare.studentrecords.registration.api.controller
            .ServiceRegistrationLookupController(lookupRepository);
    var result =
        controller.registrations("R26", UUID.randomUUID(), List.of(UUID.randomUUID()), 0, 25);
    assertThat(result.items()).isEmpty();
    assertThat(controller.registrations("", null, null, 0, 25).totalElements()).isZero();
    assertThatIllegalArgumentException()
        .isThrownBy(
            () ->
                controller.registrations(
                    "", null, Collections.nCopies(101, UUID.randomUUID()), 0, 25));
  }

  @Test
  void queriesRegistrationCardsInsideThePeriod() {
    var controller =
        new zw.ac.uz.emhare.studentrecords.registration.api.controller
            .StudentOperationsRegisterController(operations);
    assertThat(
            controller
                .registrations(null, "ALL", 0, 1, Map.of("id", UUID.randomUUID().toString()))
                .items())
        .isEmpty();
    var page =
        controller.registrations(
            UUID.randomUUID(), "DRAFT", 0, 25, Map.of("search", "R000", "sort", "studentNumber"));
    assertThat(page.items()).isEmpty();
    assertThat(page.counts()).isEmpty();
    assertThat(controller.overview(null).confirmedModules()).isZero();
    assertThat(controller.overview(UUID.randomUUID()).months()).isEmpty();
    assertThat(operations.registrations(null, "ALL", 0, 25, Map.of()).totalElements()).isZero();
    var own =
        operations.myRegistrations(
            UUID.randomUUID(),
            0,
            25,
            Map.of("sort", "totalCredits", "search", "2026", "includeContext", "true"));
    assertThat(own.totalElements()).isZero();
    assertThat(own.context().confirmedCredits()).isZero();
    assertThat(own.context().periods()).isEmpty();
    assertThat(own.context().latestConfirmed()).isNull();
    assertThat(operations.myRegistrations(UUID.randomUUID(), 1, 10, Map.of()).context()).isNull();
    assertThatIllegalArgumentException()
        .isThrownBy(() -> operations.myRegistrations(null, 0, 25, Map.of()));
  }

  @Autowired
  zw.ac.uz.emhare.studentrecords.registration.amendment.RegistrationAmendmentService amendments;

  @Autowired zw.ac.uz.emhare.studentrecords.transfer.ProgrammeTransferService transfers;

  @Autowired
  zw.ac.uz.emhare.studentrecords.reporting.registration.RegistrationReportingService exports;

  @Test
  void filtersRequestQueuesUsingTheSameSearchAndSortContract() {
    var query = Map.of("sort", "status", "search", "unmatched");
    assertThat(amendments.list(0, 25, query)).isEmpty();
    assertThat(transfers.list(0, 25, query)).isEmpty();
    assertThat(exports.requests(UUID.randomUUID(), 0, 25, query)).isEmpty();
  }

  @Autowired
  zw.ac.uz.emhare.studentrecords.reporting.registration.RegistrationSnapshotWorker worker;

  @Test
  @org.springframework.transaction.annotation.Transactional
  void registrationHistoryAndSnapshotArePrivateAndIdempotent() {
    var owner = UUID.randomUUID();
    var request =
        exports.requestExport(
            RegistrationReportType.ENROLMENT,
            zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model
                .RegistrationReportRequest.OutputFormat.XLSX,
            new RegistrationOperationalReportRepository.ReportScope(null, null, null, null),
            owner);
    assertThat(exports.jobs(owner, 0, 10, "missing").activeCount()).isOne();
    assertThat(exports.jobs(UUID.randomUUID(), 0, 10, "").items()).isEmpty();
    assertThat(exports.jobs(owner, 0, 10, "xlsx").items()).hasSize(1);
    worker.run();
    worker.run();
    assertThat(exports.jobs(owner, 0, 10, "").items().getFirst().status().name())
        .isEqualTo("GENERATING");
    assertThat(
            database.queryForObject(
                "select count(*) from integration_outbox where payload->>'reportRequestId'=?",
                Integer.class,
                request.id().toString()))
        .isOne();
  }

  @Autowired RegistrationWindowAdministrationService windows;
  @Autowired RegistrationOverrideService overrides;
  @Autowired RegistrationOperationalReportRepository operationalReports;

  @Test
  void executesScopedQueriesOnTheMigratedSchema() {
    var controller = new RegistrationGovernanceController(windows, overrides, null);
    assertThat(
            controller.windows(
                0, 25, Map.of("search", "test", "sort", "scope", "filter.name", "window")))
        .isEmpty();
    assertThat(
            controller.overrides(
                0,
                25,
                Map.of("search", "test", "sort", "studentName", "filter.status", "APPROVED")))
        .isEmpty();
    var scope = new RegistrationOperationalReportRepository.ReportScope(null, null, null, null);
    for (var report : RegistrationReportType.values()) {
      assertThat(
              operationalReports
                  .query(report, scope, 0, 25, Map.of("search", "unlikelyvalue"))
                  .rows())
          .isEmpty();
    }
  }

  @Autowired
  zw.ac.uz.emhare.studentrecords.reporting.infrastructure.persistence
          .AdmissionsRegistrationReportingRepository
      reports;

  final UUID user = UUID.randomUUID(), applicant = UUID.randomUUID();

  AcceptedOfferReadyForConversionEvent offer(String previous) {
    return new AcceptedOfferReadyForConversionEvent(
        UUID.randomUUID(),
        3,
        Instant.now(),
        UUID.randomUUID(),
        "APP1",
        UUID.randomUUID(),
        "OFF1",
        applicant,
        user,
        "A001",
        "LOCAL",
        "Tariro",
        "Moyo",
        "tariro@example.test",
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        "BA",
        "Arts",
        UUID.randomUUID(),
        LocalDate.of(2027, 1, 1),
        List.of(),
        previous != null,
        previous);
  }

  @Autowired org.springframework.jdbc.core.simple.JdbcClient usageDatabase;

  @Test
  void checksAcademicUnitReferencesAgainstTheMigratedSchema() {
    var usage =
        new zw.ac.uz.emhare.studentrecords.api.controller.AcademicUnitUsageController(
            usageDatabase);
    org.assertj.core.api.Assertions.assertThat(usage.referenced(java.util.UUID.randomUUID()))
        .isFalse();
  }

  @Test
  void reusesOneHistoricalIdentityAndRecordsTwoSeparateOffersAndEnrolments() {
    var firstOffer = offer(null);
    assertThat(reports.governsApplication(firstOffer.applicationId())).isFalse();
    var first = conversions.startConversion(firstOffer);
    assertThat(reports.governsApplication(firstOffer.applicationId())).isTrue();
    conversions.recordFinanceProvisioning(first.id(), true, null);
    conversions.recordPortalProvisioning(first.id(), true, null);
    var criteria =
        Map.of(
            "search",
            "Tariro Moyo",
            "sort",
            "primaryEmail",
            "filter.firstName",
            first.studentNumber());
    assertThat(
            new StudentLifecycleController(lifecycle, null)
                .students(0, 1, criteria)
                .getTotalElements())
        .isOne();
    var beyond = lifecycle.listStudents(RegisterQuery.page(1, 1), criteria);
    assertThat(beyond).isEmpty();
    assertThat(beyond.getTotalElements()).isOne();
    var controller = new StudentConversionController(conversions, null, review);
    assertThatIllegalArgumentException()
        .isThrownBy(
            () ->
                controller.studentEnrolments(
                    "", Collections.nCopies(101, first.id()), false, 0, 25));
    var workspace = selfService.workspaceForUser(user);
    assertThat(workspace.programmeEnrolmentCount()).isOne();
    var enrolment = workspace.defaultProgrammeEnrolment();
    verifyOutOfOrderClearance(first.studentId(), enrolment.id());
    assertThat(
            selfService
                .enrolments(
                    user,
                    true,
                    Map.of("search", enrolment.programmeCode(), "ids", enrolment.id().toString()))
                .items())
        .containsExactly(enrolment);
    assertThat(selfService.enrolments(user, false, Map.of("page", "1", "size", "1")).items())
        .isEmpty();
    assertThat(
            selfService.enrolments(user, true, Map.of("ids", UUID.randomUUID().toString())).items())
        .isEmpty();
    assertThatIllegalArgumentException()
        .isThrownBy(() -> selfService.enrolments(user, true, Map.of("ids", "id,".repeat(101))));
    var lookup = controller.studentEnrolments(first.studentNumber(), null, true, 0, 25);
    assertThat(lookup.totalElements()).isOne();
    assertThat(lookup.items().getFirst().getId()).isEqualTo(first.id());
    assertThat(conversions.studentEnrolments("", List.of(first.id()), false, 0, 1).items())
        .hasSize(1);
    assertThat(conversions.studentEnrolments("%", null, true, 0, 25).items()).isEmpty();
    var conversionsPage =
        new zw.ac.uz.emhare.studentrecords.registration.api.controller
                .StudentOperationsRegisterController(operations)
            .conversions(
                "COMPLETED",
                0,
                1,
                Map.of("search", first.studentNumber(), "sort", "studentNumber"));
    assertThat(conversionsPage.items()).hasSize(1);
    assertThat(conversionsPage.counts().get("COMPLETED")).isPositive();
    assertThat(operations.conversions("FAILED", 0, 25, Map.of()).items()).isEmpty();
    var next = offer(first.studentNumber());
    review.receive(next);
    assertThat(reports.governsApplication(next.applicationId())).isTrue();
    assertThat(reports.governsApplication(UUID.randomUUID())).isFalse();
    var request =
        review
            .pending(0, 25, Map.of("sort", "applicantName", "search", first.studentNumber()))
            .items()
            .getFirst();
    assertThatThrownBy(
            () ->
                review.verify(
                    request.id(), first.studentNumber(), "Verified graduation history", user))
        .isInstanceOf(IllegalStateException.class);
    database.update(
        "update student_programme_enrolments set status='COMPLETED',ended_at=now() where id=?",
        first.programmeEnrolmentId());
    review.verify(request.id(), first.studentNumber(), "Verified graduation history", user);
    review.verify(request.id(), first.studentNumber(), "Verified graduation history", user);
    var second =
        conversions.listConversions().stream()
            .filter(row -> row.sourceOfferId().equals(next.offerId()))
            .findFirst()
            .orElseThrow();
    conversions.recordFinanceProvisioning(second.id(), true, null);
    conversions.recordPortalProvisioning(second.id(), true, null);
    var evidence =
        new zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence(
            next.applicationId(),
            next.offerId(),
            first.studentId(),
            "NO_CHANGE",
            null,
            Instant.now().minusSeconds(60));
    assertThat(reports.verifyCorrection(evidence)).isEqualTo(evidence.verified(first.studentId()));
    for (var action :
        List.of("PROGRAMME_TRANSFER", "REGISTRATION_AMENDMENT", "LIFECYCLE_CHANGE", "UNKNOWN")) {
      var missing =
          new zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence(
              next.applicationId(),
              next.offerId(),
              first.studentId(),
              action,
              UUID.randomUUID(),
              Instant.now());
      assertThatThrownBy(() -> reports.verifyCorrection(missing))
          .isInstanceOfAny(IllegalArgumentException.class, IllegalStateException.class);
    }
    assertThatThrownBy(
            () ->
                reports.verifyCorrection(
                    new zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence(
                        next.applicationId(),
                        first.sourceOfferId(),
                        first.studentId(),
                        "NO_CHANGE",
                        null,
                        Instant.now())))
        .isInstanceOf(IllegalStateException.class);
    var reviewStart = Instant.now().minusSeconds(60);
    var change =
        lifecycle.requestStatusChange(
            first.studentId(),
            zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentStatus.DEFERRED,
            LocalDate.now(),
            null,
            "Approved deferral for returning student",
            user);
    var linkedDecision =
        new zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence(
            next.applicationId(),
            next.offerId(),
            first.studentId(),
            "LIFECYCLE_CHANGE",
            change.id(),
            reviewStart);
    assertThatThrownBy(() -> reports.verifyCorrection(linkedDecision))
        .isInstanceOf(IllegalStateException.class);
    lifecycle.approve(
        change.id(), "Registry approved the deferral", change.version(), UUID.randomUUID());
    assertThat(reports.verifyCorrection(linkedDecision))
        .isEqualTo(linkedDecision.verified(first.studentId()));
    var priorPeriod =
        new zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence(
            next.applicationId(),
            next.offerId(),
            first.studentId(),
            "LIFECYCLE_CHANGE",
            change.id(),
            Instant.now().plusSeconds(60));
    assertThatThrownBy(() -> reports.verifyCorrection(priorPeriod))
        .isInstanceOf(IllegalStateException.class);
    assertThat(second.studentId()).isEqualTo(first.studentId());
    assertThat(second.studentNumber()).isEqualTo(first.studentNumber());
    assertThat(second.programmeEnrolmentId()).isNotEqualTo(first.programmeEnrolmentId());
    assertThat(review.pending(0, 25, Map.of()).items()).isEmpty();
    assertThat(reports.findOutcomes(java.util.List.of(next.applicationId())))
        .filteredOn(row -> next.offerId().equals(row.sourceOfferId()))
        .singleElement()
        .satisfies(
            row -> {
              assertThat(row.sourceApplicationId()).isEqualTo(next.applicationId());
              assertThat(row.studentNumber()).isEqualTo(first.studentNumber());
            });
    assertThat(
            database.queryForObject(
                "select count(*) from students where user_id=?", Integer.class, user))
        .isOne();
    assertThat(
            database.queryForObject(
                "select count(*) from student_conversion_requests where student_id=? and"
                    + " status='COMPLETED'",
                Integer.class,
                first.studentId()))
        .isEqualTo(2);
  }

  @Autowired
  zw.ac.uz.emhare.studentrecords.integration.StudentFinancialClearanceEvaluatedEventListener
      clearanceListener;

  @Autowired
  zw.ac.uz.emhare.studentrecords.registration.eligibility.RegistrationEligibilityProjectionService
      projections;

  private void verifyOutOfOrderClearance(UUID studentId, UUID enrolmentId) {
    var session = UUID.randomUUID();
    var period = UUID.randomUUID();
    var account = UUID.randomUUID();
    var latest =
        zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession
            .clearanceRequestId(session, 2);
    for (int sequence : List.of(2, 1)) {
      var request =
          zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession
              .clearanceRequestId(session, sequence);
      var at = Instant.now();
      var event =
          new zw.ac.uz.emhare.common.messaging.StudentFinancialClearanceEvaluatedEvent(
              UUID.randomUUID(),
              1,
              at,
              UUID.randomUUID(),
              0,
              request,
              session,
              studentId,
              enrolmentId,
              period,
              account,
              null,
              "USD",
              sequence == 2 ? java.math.BigDecimal.TEN : java.math.BigDecimal.ZERO,
              sequence == 1,
              sequence == 1 ? "CLEARED" : "OUTSTANDING_BALANCE",
              "Finance threshold evaluated",
              at);
      var message =
          new org.springframework.amqp.core.Message(
              new tools.jackson.databind.ObjectMapper().writeValueAsBytes(event));
      clearanceListener.handle(message);
      clearanceListener.handle(message);
      assertThat(
              projections.clearanceForRequest(studentId, enrolmentId, period, latest).isCleared())
          .isFalse();
    }
    assertThat(
            database.queryForObject(
                "select count(*) from student_financial_clearance_projections_aud where request_event_id=?",
                Long.class,
                latest))
        .isOne();
  }
}
