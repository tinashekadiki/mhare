package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ProgrammeChoiceDecisionRepository;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.*;

/**
 * @author Tinashe K
 */
class FacultySelectionTest {
  private final UUID actor = UUID.randomUUID();
  private final UUID unit = UUID.randomUUID();

  private CoreUserSummary staff(String status) {
    return new CoreUserSummary(actor, actor, "staff", "staff@example.test", "Staff", status);
  }

  @Test
  void absentAndInactiveIdentitiesCannotUseCentralPermissions() {
    for (var profile :
        List.of(
            new CoreCurrentUserProfile(
                staff("DISABLED"),
                List.of(),
                List.of(),
                List.of("ADMISSIONS_APPLICATION_REVIEW"),
                true),
            new CoreCurrentUserProfile(
                null, List.of(), List.of(), List.of("ADMISSIONS_CASE_READ"), true))) {
      assertThat(FacultySelection.central(profile)).isFalse();
      assertThat(FacultySelection.units(profile)).isEmpty();
    }
  }

  @Test
  void scopedGrantsCannotBePromotedToCentralAccess() {
    for (var code : List.of("ADMISSIONS_CASE_READ", "ADMISSIONS_APPLICATION_REVIEW")) {
      var grant =
          new AuthorizationGrantSummary(UUID.randomUUID(), "STAFF", code, "ACADEMIC_UNIT", unit);
      var scoped =
          new CoreCurrentUserProfile(
              staff("ACTIVE"),
              List.of(),
              List.of(),
              List.of(code),
              true,
              new AuthorizationAccessSummary(actor, List.of(grant), List.of(), 1));
      assertThat(FacultySelection.central(scoped)).isFalse();
      assertThat(
              FacultySelection.central(
                  new CoreCurrentUserProfile(
                      staff("ACTIVE"), List.of(), List.of(), List.of(code), true)))
          .isTrue();
    }
    var role =
        new CoreRoleAssignmentSummary(
            UUID.randomUUID(), UUID.randomUUID(), "ACADEMIC_UNIT_STAFF", "Faculty", unit);
    var faculty =
        new CoreCurrentUserProfile(
            staff("ACTIVE"), List.of(role), List.of(), List.of("ADMISSIONS_CASE_READ"), true);
    assertThat(FacultySelection.central(faculty)).isFalse();
    var review = mock(AcademicReview.class);
    when(review.getHierarchyPathJson()).thenReturn("[]");
    when(review.getRecommendationAcademicUnitId()).thenReturn(UUID.randomUUID());
    assertThat(FacultySelection.mayRecommend(faculty, review)).isFalse();
    assertThat(FacultySelection.mayRecommend(null, review)).isFalse();
  }

  @Test
  void aLaterChoiceRequiresEarlierFinalApplicantRejections() {
    var review = mock(AcademicReview.class);
    var app = mock(Application.class);
    when(review.getApplication()).thenReturn(app);
    when(app.getId()).thenReturn(actor);
    when(review.getChoiceRank()).thenReturn(2);
    var reviewed = mock(ApplicationProgrammeChoice.class);
    when(review.getProgrammeChoice()).thenReturn(reviewed);
    when(reviewed.getChoiceSource()).thenReturn(ProgrammeChoiceSource.APPLICANT_CHOICE);
    var decisions = mock(ProgrammeChoiceDecisionRepository.class);
    var decision = mock(ProgrammeChoiceDecision.class);
    var choice = mock(ApplicationProgrammeChoice.class);
    when(decisions.findAllByApplicationIdAndDeletedAtIsNullOrderByDecidedAtDesc(actor))
        .thenReturn(List.of(decision));
    when(decision.getProgrammeChoice()).thenReturn(choice);
    assertThat(FacultySelection.priorRejections(review, decisions)).isFalse();
    when(decision.getDecision()).thenReturn(DecisionOutcome.REJECT);
    assertThat(FacultySelection.priorRejections(review, decisions)).isFalse();
    when(choice.getChoiceSource()).thenReturn(ProgrammeChoiceSource.APPLICANT_CHOICE);
    assertThat(FacultySelection.priorRejections(review, decisions)).isFalse();
    when(choice.getChoiceStatus()).thenReturn(ProgrammeChoiceStatus.REJECTED);
    when(choice.getChoiceRank()).thenReturn(2, 1);
    assertThat(FacultySelection.priorRejections(review, decisions)).isFalse();
    assertThat(FacultySelection.priorRejections(review, decisions)).isTrue();
  }

  @Test
  void anAdmissionsAssignmentIsRoutedWithoutEarlierPreferenceRejections() {
    var review = mock(AcademicReview.class);
    var assigned = mock(ApplicationProgrammeChoice.class);
    when(review.getChoiceRank()).thenReturn(4);
    when(review.getProgrammeChoice()).thenReturn(assigned);
    when(assigned.getChoiceSource()).thenReturn(ProgrammeChoiceSource.ADMISSIONS_REASSIGNMENT);
    var decisions = mock(ProgrammeChoiceDecisionRepository.class);

    assertThat(FacultySelection.priorRejections(review, decisions)).isTrue();
    org.mockito.Mockito.verifyNoInteractions(decisions);
  }
}
