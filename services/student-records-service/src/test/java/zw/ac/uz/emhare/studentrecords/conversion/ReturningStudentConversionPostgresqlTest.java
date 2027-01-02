package zw.ac.uz.emhare.studentrecords.conversion;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import zw.ac.uz.emhare.common.admissions.OfferRegistration;
import zw.ac.uz.emhare.common.messaging.AcceptedOfferReadyForConversionEvent;
import zw.ac.uz.emhare.common.messaging.ConvertedApplicantPhoneEvent;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.studentrecords.conversion.api.controller.OfferRegistrationController;
import zw.ac.uz.emhare.studentrecords.conversion.api.controller.StudentConversionController;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;
import zw.ac.uz.emhare.studentrecords.integration.ConvertedApplicantPhoneListener;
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

  @Container
  static final GenericContainer<?> valkey =
      new GenericContainer<>("valkey/valkey:9-alpine").withExposedPorts(6379);

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry p) {
    org.flywaydb.core.Flyway.configure()
        .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .load()
        .migrate();
    p.add("spring.data.redis.host", valkey::getHost);
    p.add("spring.data.redis.port", () -> valkey.getMappedPort(6379));
    p.add("emhare.registration-limit.searches-per-minute", () -> 1);
    p.add("emhare.registration-limit.verifications-per-five-minutes", () -> 2);
    p.add("spring.datasource.url", postgres::getJdbcUrl);
    p.add("spring.datasource.username", postgres::getUsername);
    p.add("spring.datasource.password", postgres::getPassword);
  }

  @Autowired ReturningStudentReviewService review;
  @Autowired StudentConversionService conversions;
  @Autowired StudentNumberReservations reservations;
  @Autowired StudentProfileRepository profiles;
  @Autowired OfferRegistrationController registrationController;

  @Test
  void mvcProtectsSearchAliasesAndReturnsOneVerificationFailure(
      @Autowired WebApplicationContext application) throws Exception {
    var mvc = MockMvcBuilders.webAppContextSetup(application).build();
    var token = Jwt.withTokenValue("test").header("alg", "test").subject(user.toString()).build();
    var staff =
        new JwtAuthenticationToken(
            token,
            List.of(
                new SimpleGrantedAuthority("PERM_STUDENT_RECORDS_PROFILE_READ"),
                new SimpleGrantedAuthority("PERM_STUDENT_RECORDS_CONVERSION_MANAGE")));
    var context = SecurityContextHolder.getContext();
    var previous = offer(null);
    profiles.saveAndFlush(new StudentProfile("R420123K", previous));
    try {
      context.setAuthentication(staff);
      mvc.perform(get("/api/student-records/students").principal(staff).param("search", "R420123K"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.content[0].studentNumber").value("R420123K"));
      mvc.perform(
              get("/api/student-records/conversions/identity-reviews")
                  .principal(staff)
                  .param("filter.declaredStudentNumber", "R429999Y"))
          .andExpect(status().isTooManyRequests())
          .andExpect(header().exists("Retry-After"));
      mvc.perform(
              get("/api/student-records/registration-reports/register")
                  .principal(staff)
                  .param("filter.Student number", "FR420001C"))
          .andExpect(status().isTooManyRequests());
      var path = "/api/student-records/conversions/identity-reviews/{id}/verify";
      for (String number : List.of("R420123K", "R420001C", "FR420002A")) {
        var result =
            mvc.perform(
                post(path, UUID.randomUUID())
                    .principal(staff)
                    .contentType("application/json")
                    .content(
                        "{\"permanentNumber\":\""
                            + number
                            + "\",\"evidence\":\"Registry file checked\"}"));
        if (number.startsWith("FR")) result.andExpect(status().isTooManyRequests());
        else
          result
              .andExpect(status().isBadRequest())
              .andExpect(
                  jsonPath("$.detail").value("The registration details could not be verified."));
      }
      for (String number : List.of("R420123K", "R420001C")) {
        var unauthorised =
            new JwtAuthenticationToken(
                Jwt.withTokenValue("other")
                    .header("alg", "test")
                    .subject(UUID.randomUUID().toString())
                    .build(),
                List.of());
        context.setAuthentication(unauthorised);
        mvc.perform(
                get("/api/student-records/students")
                    .principal(unauthorised)
                    .param("search", number))
            .andExpect(status().isForbidden())
            .andExpect(
                jsonPath("$.detail")
                    .value("You do not have permission to perform this operation."));
      }
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Test
  void onlyAdmissionsServiceCanReserveNumbers() {
    var request = new OfferRegistration.Request(user, UUID.randomUUID(), "LOCAL", 2027, false);
    var context = SecurityContextHolder.getContext();
    try {
      for (String username : List.of("applicant", "service-account-emhare-admissions-service")) {
        var jwt =
            Jwt.withTokenValue("test")
                .header("alg", "none")
                .subject("test")
                .claim("azp", "emhare-admissions-service")
                .claim("preferred_username", username)
                .build();
        context.setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
        if (username.equals("applicant"))
          assertThatThrownBy(() -> registrationController.reserve(request))
              .isInstanceOf(AccessDeniedException.class);
        else
          assertThat(registrationController.reserve(request).registrationNumber())
              .startsWith("R27");
      }
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Test
  void concurrentPublicationsReserveOnePermanentNumberBeforeEnrolment() throws Exception {
    var event = offer(null);
    var request = new OfferRegistration.Request(user, event.offerId(), "LOCAL", 2027, false);
    try (var executor = java.util.concurrent.Executors.newFixedThreadPool(3)) {
      var attempts =
          executor.invokeAll(
              Collections.nCopies(
                  3,
                  (java.util.concurrent.Callable<String>)
                      () -> reservations.reserve(request).registrationNumber()));
      var number = attempts.getFirst().get();
      assertThat(number).startsWith("R27");
      for (var attempt : attempts) assertThat(attempt.get()).isEqualTo(number);
      assertThat(
              database.queryForObject(
                  "select count(*) from students where user_id=?", Integer.class, user))
          .isZero();
      assertThat(
              database.queryForObject(
                  "select count(*) from student_number_reservations_aud where user_id=?",
                  Integer.class,
                  user))
          .isOne();
      var replacement =
          new OfferRegistration.Request(user, UUID.randomUUID(), "LOCAL", 2028, false);
      assertThat(reservations.reserve(replacement).registrationNumber()).isEqualTo(number);
      var converted = conversions.startConversion(event);
      assertThat(converted.studentNumber()).isEqualTo(number);
      assertThat(conversions.startConversion(event).studentNumber()).isEqualTo(number);
      assertThat(reservations.reserve(request).registrationNumber()).isEqualTo(number);
    }
  }

  @Test
  void concurrentApplicantsGetPrivateSequencesAndIndependentPublicNumbers() throws Exception {
    try (var executor = java.util.concurrent.Executors.newFixedThreadPool(5)) {
      var results =
          executor.invokeAll(
              Collections.nCopies(
                  32,
                  (java.util.concurrent.Callable<String>)
                      () ->
                          reservations
                              .reserve(
                                  new OfferRegistration.Request(
                                      UUID.randomUUID(), UUID.randomUUID(), "LOCAL", 2042, false))
                              .registrationNumber()));
      var numbers = new HashSet<String>();
      for (var result : results) {
        String number = result.get();
        assertThat(number).matches("R42[0-9]{4}[ACDEFHJKMNPRTUVWXY]");
        assertThat(numbers.add(number)).isTrue();
      }
      assertThat(numbers)
          .anyMatch(number -> Integer.parseInt(number.substring(3, 7)) >= results.size());
      for (String table :
          List.of("student_number_reservations", "student_number_reservations_aud")) {
        assertThat(
                database.queryForList(
                    "select allocation_sequence from "
                        + table
                        + " where number_prefix='R' and cohort_year=2042 order by"
                        + " allocation_sequence",
                    Long.class))
            .containsExactlyElementsOf(
                java.util.stream.LongStream.range(0, results.size()).boxed().toList());
      }
    }
  }

  @Test
  @org.springframework.transaction.annotation.Transactional
  void skipsHistoricalProfilesAndDeletedReservationsEvenWhenOnlyOneNumberRemains() {
    var properties = new StudentReferenceNumberProperties();
    properties.setSerialDigits(1);
    properties.setCheckLetters("A");
    var random = org.mockito.Mockito.mock(java.security.SecureRandom.class);
    org.mockito.Mockito.when(random.nextLong(10L)).thenReturn(8L);
    var generator = new StudentNumberGenerator(database, properties, random);
    database.update(
        """
        insert into student_number_reservations
          (id, user_id, source_offer_id, student_number, created_at, updated_at, deleted_at)
        select gen_random_uuid(), gen_random_uuid(), gen_random_uuid(), 'FR43' || digit || 'A',
            now(), now(), case when digit = 8 then now() end
        from generate_series(0, 9) as digit where digit not in (3, 9)
        """);
    profiles.saveAndFlush(new StudentProfile("FR439A", offer(null)));
    var request =
        new OfferRegistration.Request(UUID.randomUUID(), UUID.randomUUID(), "SADC", 2043, false);
    assertThat(generator.newReservation(request).getStudentNumber()).isEqualTo("FR433A");
  }

  @Test
  void foreignApplicantsHaveDistinctNumbersAndUnmatchedReturnsAwaitRegistry() {
    var foreign = new OfferRegistration.Request(user, UUID.randomUUID(), "SADC", 2028, false);
    var another =
        new OfferRegistration.Request(UUID.randomUUID(), UUID.randomUUID(), "SADC", 2028, false);
    var number = reservations.reserve(foreign).registrationNumber();
    assertThat(number)
        .startsWith("FR28")
        .isNotEqualTo(reservations.reserve(another).registrationNumber());
    var returning =
        new OfferRegistration.Request(UUID.randomUUID(), UUID.randomUUID(), "LOCAL", 2027, true);
    assertThat(reservations.reserve(returning).registrationNumber()).isNull();
  }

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

  @Test
  void restoresOnlyAMatchingMissingPhoneOnce(@Autowired ConvertedApplicantPhoneListener listener) {
    var original = offer(null);
    var student = profiles.saveAndFlush(new StudentProfile("R420841A", original));
    var id = student.getId();
    var offerId = original.offerId();
    listener.receive(contact(UUID.randomUUID(), user, offerId, "0771234567"));
    listener.receive(contact(id, UUID.randomUUID(), offerId, "0771234567"));
    listener.receive(contact(id, user, UUID.randomUUID(), "0771234567"));
    listener.receive(contact(id, user, offerId, "invalid"));
    assertThat(profiles.findById(id).orElseThrow().getPrimaryPhone()).isNull();

    var valid = contact(id, user, offerId, "0771234567");
    listener.receive(valid);
    listener.receive(valid);
    listener.receive(contact(id, user, offerId, "0777654321"));
    assertThat(profiles.findById(id).orElseThrow().getPrimaryPhone()).isEqualTo("+263771234567");
    assertThatThrownBy(
            () ->
                listener.receive(
                    new org.springframework.amqp.core.Message(
                        "{\"schemaVersion\":2}".getBytes(java.nio.charset.StandardCharsets.UTF_8))))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private org.springframework.amqp.core.Message contact(
      UUID studentId, UUID userId, UUID offerId, String phone) {
    var event =
        new ConvertedApplicantPhoneEvent(UUID.randomUUID(), 1, studentId, userId, offerId, phone);
    return new org.springframework.amqp.core.Message(
        new tools.jackson.databind.ObjectMapper().writeValueAsBytes(event));
  }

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
        previous,
        null);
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
                "select count(*) from student_financial_clearance_projections_aud where"
                    + " request_event_id=?",
                Long.class,
                latest))
        .isOne();
  }
}
