package zw.ac.uz.emhare.admissions.domain.model;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

/**
 * Invalid attendance, calendar and decision records leave the existing case unchanged. @author
 * Tinashe K
 */
class AdmissionsCaseValidationTest {
  final UUID applicationId = UUID.randomUUID(),
      requestId = UUID.randomUUID(),
      origin = UUID.randomUUID(),
      destination = UUID.randomUUID(),
      actor = UUID.randomUUID();
  final Instant now = Instant.parse("2026-12-09T08:00:00Z");
  final LocalDate start = LocalDate.of(2025, 1, 1);
  final String reason = "An authorised case review";

  @Test
  void standardPostgraduateRoutesRetainMandatoryEvidenceWhenFlagsAreOff() {
    var sections =
        zw.ac.uz.emhare.admissions.application.ApplicationSectionTemplate.defaults(
            new ApplicationType("POSTGRAD", "Postgraduate", false, false));
    assertThat(sections)
        .extracting(zw.ac.uz.emhare.admissions.application.ApplicationSectionTemplate::code)
        .contains("EMPLOYMENT_HISTORY", "REFEREES");
    assertThat(
            sections.stream()
                .filter(section -> section.code().equals("REFEREES"))
                .findFirst()
                .orElseThrow()
                .minimumRecords())
        .isEqualTo(2);
  }

  @ParameterizedTest
  @CsvSource({",ZW", "' ',ZW", "School,", "School,ZWE"})
  void attendanceRejectsIncompleteSchoolIdentity(String name, String country) {
    var attendance = new ApplicantSchoolAttendance(null);
    assertThatIllegalArgumentException()
        .isThrownBy(() -> attendance.update(name, country, start, null, 0));
    assertThat(attendance.getSchoolName()).isNull();
  }

  @Test
  void attendancePreservesTheSavedPeriodOnInvalidOrStaleEdits() {
    var attendance = new ApplicantSchoolAttendance(null);
    attendance.update(" College ", "zw", start, null, 0);
    assertThatIllegalArgumentException()
        .isThrownBy(() -> attendance.update("Later", "US", null, null, 0));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> attendance.update("Later", "US", start, start.minusDays(1), 0));
    assertThatIllegalStateException()
        .isThrownBy(() -> attendance.update("Later", "US", start, start, 1));
    assertThat(attendance.getSchoolName()).isEqualTo("College");
    assertThat(attendance.getCountryCode()).isEqualTo("ZW");
    assertThat(attendance.getEndedOn()).isNull();
  }

  private ApplicationIntakeMovement movement(
      UUID target, ApplicationStatus status, String evidence) {
    return new ApplicationIntakeMovement(
        applicationId,
        requestId,
        origin,
        target,
        status,
        1,
        actor,
        evidence,
        now,
        "FEE_FREE",
        null);
  }

  @Test
  void replayMustMatchBothIntakesTheActorAndTheReason() {
    var move = movement(destination, ApplicationStatus.ACCEPTED, reason);
    assertThat(move.matches(origin, destination, actor, " " + reason + " ")).isTrue();
    assertThat(move.matches(destination, destination, actor, reason)).isFalse();
    assertThat(move.matches(origin, origin, actor, reason)).isFalse();
    assertThat(move.matches(origin, destination, requestId, reason)).isFalse();
    assertThat(move.matches(origin, destination, actor, "Another reason")).isFalse();
    assertThatIllegalStateException()
        .isThrownBy(() -> movement(origin, ApplicationStatus.DRAFT, reason));
    assertThatIllegalStateException()
        .isThrownBy(() -> movement(destination, ApplicationStatus.CONVERTED, reason));
  }

  @Test
  void moveAndCorrectionRequireMeaningfulBoundedEvidence() {
    for (String invalid : new String[] {null, " short ", "x".repeat(1001)}) {
      assertThatIllegalArgumentException()
          .isThrownBy(() -> movement(destination, ApplicationStatus.DRAFT, invalid));
      assertThatIllegalArgumentException()
          .isThrownBy(
              () ->
                  new AdmissionDecisionCorrection(
                      applicationId, requestId, ApplicationStatus.OFFERED, 1, invalid, actor, now));
    }
    assertThatIllegalStateException()
        .isThrownBy(
            () ->
                new AdmissionDecisionCorrection(
                    applicationId, requestId, ApplicationStatus.DRAFT, 1, reason, actor, now));
  }

  @Test
  void choiceChangeWindowRequiresBothDatesInOrderAndAReason() {
    var window = new IntakeChoiceChangeWindow(origin);
    for (String invalid : new String[] {null, "short", "x".repeat(1001)})
      assertThatIllegalArgumentException()
          .isThrownBy(() -> window.configure(now, now.plusSeconds(5), invalid));
    assertThatIllegalArgumentException().isThrownBy(() -> window.configure(null, now, reason));
    assertThatIllegalArgumentException().isThrownBy(() -> window.configure(now, null, reason));
    assertThatIllegalArgumentException().isThrownBy(() -> window.configure(now, now, reason));
    window.configure(now, now.plusSeconds(5), reason);
    assertThat(window.openAt(now.minusSeconds(1))).isFalse();
    assertThat(window.openAt(now)).isTrue();
    assertThat(window.openAt(now.plusSeconds(6))).isFalse();
    window.configure(null, null, reason);
    assertThat(window.openAt(now)).isFalse();
  }
}
