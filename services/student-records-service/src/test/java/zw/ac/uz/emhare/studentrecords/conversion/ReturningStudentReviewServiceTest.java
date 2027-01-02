package zw.ac.uz.emhare.studentrecords.conversion;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.common.messaging.AcceptedOfferReadyForConversionEvent;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.*;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.*;

class ReturningStudentReviewServiceTest {
  private static final String UNVERIFIED = "The registration details could not be verified.";
  final UUID user = UUID.randomUUID(), actor = UUID.randomUUID();
  final AcceptedOfferReadyForConversionEvent event =
      new AcceptedOfferReadyForConversionEvent(
          UUID.randomUUID(),
          3,
          Instant.now(),
          UUID.randomUUID(),
          "APP",
          UUID.randomUUID(),
          "OFF",
          UUID.randomUUID(),
          user,
          "A001",
          "LOCAL",
          "Tariro",
          "Moyo",
          "test@example.test",
          UUID.randomUUID(),
          UUID.randomUUID(),
          UUID.randomUUID(),
          "BA",
          "Arts",
          UUID.randomUUID(),
          LocalDate.now(),
          List.of(),
          true,
          "R190001C",
          null);
  final ReturningStudentReviewRepository reviews = mock(ReturningStudentReviewRepository.class);
  final StudentProfileRepository students = mock(StudentProfileRepository.class);
  final StudentConversionService conversions = mock(StudentConversionService.class);
  final zw.ac.uz.emhare.common.persistence.RegisterReader reader =
      mock(zw.ac.uz.emhare.common.persistence.RegisterReader.class);
  final ReturningStudentReviewService service =
      new ReturningStudentReviewService(reviews, students, conversions, Clock.systemUTC(), reader);

  @Test
  void declaredHistoricalIdentityWaitsForRegistryWithoutCreatingAnEnrolment() {
    service.receive(event);
    verify(reviews).save(any(ReturningStudentReview.class));
    verify(conversions, never()).startConversion(any());
    when(reviews.existsByOfferId(event.offerId())).thenReturn(true);
    service.receive(event);
    verify(reviews, times(1)).save(any());
  }

  @Test
  void onlyTheVerifiedOwnerAndPermanentNumberCanBeUsed() {
    var review = new ReturningStudentReview(event);
    var id = UUID.randomUUID();
    when(reviews.lockById(id)).thenReturn(Optional.of(review));
    var profile = new StudentProfile("R190001C", event);
    when(students.lockByUserId(user)).thenReturn(Optional.of(profile));
    service.verify(id, "R190001C", "Identity verified against the Registry file", actor);
    verify(conversions).startForVerifiedStudent(event, profile);
    assertThat(
            service
                .verify(id, "R190001C", "Identity verified against the Registry file", actor)
                .resolved())
        .isTrue();
    verify(conversions, times(1)).startForVerifiedStudent(any(), any());
  }

  @Test
  void invalidRegistryEvidenceCannotStartAHistoricalLink() {
    var id = UUID.randomUUID();
    String evidence = "Original Registry record checked";
    for (String number : Arrays.asList(null, " ")) {
      assertThatIllegalArgumentException()
          .isThrownBy(() -> service.verify(id, number, evidence, actor));
    }
    for (String invalid : Arrays.asList(null, "short", "x".repeat(1001))) {
      assertThatIllegalArgumentException()
          .isThrownBy(() -> service.verify(id, "R190001C", invalid, actor));
    }
    assertThatIllegalArgumentException()
        .isThrownBy(() -> service.verify(id, "R190001C", evidence, null));
    verifyNoInteractions(reviews, students, conversions);
  }

  @Test
  void missingReviewAndUnknownHistoricalNumberLeaveTheOfferPending() {
    var id = UUID.randomUUID();
    String evidence = "Original Registry record checked";
    assertThatIllegalArgumentException()
        .isThrownBy(() -> service.verify(id, "r190001c", evidence, actor))
        .withMessage(UNVERIFIED);
    var review = new ReturningStudentReview(event);
    when(reviews.lockById(id)).thenReturn(Optional.of(review));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> service.verify(id, " r190001c ", evidence, actor))
        .withMessage(UNVERIFIED);
    when(reader.read(
            eq(ReturningStudentReview.class),
            contains("verifiedAt is null"),
            anyMap(),
            anyMap(),
            anyString(),
            anyMap(),
            any()))
        .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(review)));
    assertThat(service.pending(0, 25, Map.of()).items())
        .singleElement()
        .satisfies(item -> assertThat(item.resolved()).isFalse());
    review.resolve("R190001C", evidence, actor, Instant.now());
    assertThatIllegalArgumentException()
        .isThrownBy(() -> service.verify(id, "R199999A", evidence, actor))
        .withMessage(UNVERIFIED);
    verifyNoInteractions(conversions);
  }

  @Test
  void conflictingAccountStaysPending() {
    var review = new ReturningStudentReview(event);
    var id = UUID.randomUUID();
    when(reviews.lockById(id)).thenReturn(Optional.of(review));
    var unrelated = mock(StudentProfile.class);
    when(unrelated.getStudentNumber()).thenReturn("R199999D");
    when(students.lockByUserId(user)).thenReturn(Optional.of(unrelated));
    assertThatThrownBy(() -> service.verify(id, "R190001C", "Checked the original record", actor))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(UNVERIFIED);
    verifyNoInteractions(conversions);
  }
}
