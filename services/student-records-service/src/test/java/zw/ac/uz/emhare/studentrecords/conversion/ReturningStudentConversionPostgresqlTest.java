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
  @Autowired zw.ac.uz.emhare.studentrecords.lifecycle.StudentLifecycleService lifecycle;
  @Autowired JdbcTemplate database;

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
    var usage = new zw.ac.uz.emhare.studentrecords.api.controller.AcademicUnitUsageController(usageDatabase);
    org.assertj.core.api.Assertions.assertThat(usage.referenced(java.util.UUID.randomUUID())).isFalse();
  }

  @Test
  void reusesOneHistoricalIdentityAndRecordsTwoSeparateOffersAndEnrolments() {
    var firstOffer = offer(null);
    assertThat(reports.governsApplication(firstOffer.applicationId())).isFalse();
    var first = conversions.startConversion(firstOffer);
    assertThat(reports.governsApplication(firstOffer.applicationId())).isTrue();
    conversions.recordFinanceProvisioning(first.id(), true, null);
    conversions.recordPortalProvisioning(first.id(), true, null);
    var next = offer(first.studentNumber());
    review.receive(next);
    assertThat(reports.governsApplication(next.applicationId())).isTrue();
    assertThat(reports.governsApplication(UUID.randomUUID())).isFalse();
    var request = review.pending().getFirst();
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
    assertThat(review.pending()).isEmpty();
    assertThat(reports.findOutcomes())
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
}
