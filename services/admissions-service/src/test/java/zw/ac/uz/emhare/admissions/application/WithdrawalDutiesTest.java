package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.security.access.AccessDeniedException;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.*;
import zw.ac.uz.emhare.admissions.integration.AdmissionsIntegrationOutboxService;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.*;

/**
 * Applicant and staff withdrawals retain the scope and actor of each decision. @author Tinashe K
 */
class WithdrawalDutiesTest {
  private final UUID id = UUID.randomUUID(), actor = UUID.randomUUID();
  private final Instant now = Instant.parse("2027-01-20T03:00:00Z");
  private final String reason = "Applicant confirmed their withdrawal";
  private final ApplicationRepository cases = mock();
  private final AdmissionOfferRepository offers = mock();
  private final OfferStatusEventRepository offerHistory = mock();
  private final ApplicationStatusEventRepository history = mock();
  private final AcademicReviewRepository reviews = mock();
  private final AdmissionsIntegrationOutboxService messages = mock();
  private final ApplicationWithdrawalService service =
      new ApplicationWithdrawalService(
          cases,
          offers,
          offerHistory,
          history,
          reviews,
          messages,
          Clock.fixed(now, ZoneOffset.UTC));
  private final Application application = mock();

  CoreCurrentUserProfile staff(String... permissions) {
    return new CoreCurrentUserProfile(
        new CoreUserSummary(actor, null, "staff", null, "Staff", "ACTIVE"),
        List.of(),
        List.of(),
        List.of(permissions),
        true);
  }

  @BeforeEach
  void caseExists() {
    when(cases.lockActiveApplication(id)).thenReturn(Optional.of(application));
  }

  @Test
  void applicantIntentIsRecordedOnceEvenWhenRetried() {
    when(application.requestWithdrawal(actor, reason, now)).thenReturn(true, false);
    service.request(id, actor, reason);
    service.request(id, actor, reason);
    verify(history).save(any());
    assertThatThrownBy(() -> service.request(UUID.randomUUID(), actor, reason))
        .hasMessageContaining("not found");
  }

  @ParameterizedTest
  @CsvSource({
    "ADMISSIONS_CASE_READ,false,true",
    "ADMISSIONS_APPLICATION_REVIEW,false,true",
    "ADMISSIONS_RESEARCH_CASE_READ,true,true",
    "ADMISSIONS_RESEARCH_CASE_READ,false,false",
    "UNRELATED,true,false"
  })
  void caseScopeAndWithdrawalDutyAreIndependent(String scope, boolean research, boolean allowed) {
    when(application.isResearchCase()).thenReturn(research);
    assertThatThrownBy(() -> service.decide(id, staff(scope), reason))
        .isInstanceOf(AccessDeniedException.class);
    var officer = staff(scope, "ADMISSIONS_APPLICATION_WITHDRAW");
    if (allowed) {
      service.decide(id, officer, reason);
      verify(application).recordWithdrawal(actor, reason, now);
    } else
      assertThatThrownBy(() -> service.decide(id, officer, reason))
          .isInstanceOf(AccessDeniedException.class);
    verifyNoInteractions(history, offerHistory, messages);
  }

  @Test
  void changedOffersAndOpenReviewsCloseAndOnlyOneNoticeFollows() {
    var officer = staff("ADMISSIONS_CASE_READ", "ADMISSIONS_APPLICATION_WITHDRAW");
    when(application.recordWithdrawal(actor, reason, now)).thenReturn(true, false);
    var active = mock(AdmissionOffer.class);
    var expired = mock(AdmissionOffer.class);
    when(active.getStatus()).thenReturn(OfferStatus.SENT, OfferStatus.WITHDRAWN);
    when(active.withdrawWithApplication(actor, reason)).thenReturn(true);
    when(offers.lockForApplicationWithdrawal(id)).thenReturn(List.of(active, expired));
    var previous = new ArrayList<AcademicReview>();
    for (var stage : AcademicReviewStatus.values()) {
      var review = mock(AcademicReview.class);
      when(review.getStatus()).thenReturn(stage);
      previous.add(review);
    }
    when(reviews.findAllByApplicationIdAndDeletedAtIsNullOrderByCreatedAtDesc(id))
        .thenReturn(previous);
    service.decide(id, officer, reason);
    service.decide(id, officer, reason);
    verify(offerHistory).save(any());
    verify(messages).enqueueCurrentOfferPublicationStatus(active);
    verify(messages, never()).enqueueCurrentOfferPublicationStatus(expired);
    verify(messages).enqueueApplicationWithdrawalNotification(application);
    for (var review : previous) {
      boolean completed =
          Set.of(AcademicReviewStatus.COMPLETED, AcademicReviewStatus.CANCELLED)
              .contains(review.getStatus());
      verify(review, times(completed ? 0 : 1)).cancel(now);
    }
  }
}
