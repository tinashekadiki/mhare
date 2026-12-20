package zw.ac.uz.emhare.studentrecords.identitycard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import zw.ac.uz.emhare.common.messaging.AcceptedOfferReadyForConversionEvent;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProgrammeEnrolmentRepository;
import zw.ac.uz.emhare.studentrecords.identitycard.api.controller.StudentIdentityCardController;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCard;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCardEvent;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCardStatus;
import zw.ac.uz.emhare.studentrecords.identitycard.infrastructure.persistence.StudentIdentityCardEventRepository;
import zw.ac.uz.emhare.studentrecords.identitycard.infrastructure.persistence.StudentIdentityCardRepository;
import zw.ac.uz.emhare.studentrecords.integration.StudentRecordsIntegrationOutboxService;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationStatus;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationSessionRepository;

/** Governs issue, ownership, loss, and replacement of official student cards. @author Tinashe K */
class StudentIdentityCardServiceTest {
  private static final Instant NOW = Instant.parse("2026-09-02T08:00:00Z");
  private final UUID userId = UUID.randomUUID();
  private StudentIdentityCardRepository cards;
  private StudentIdentityCardEventRepository events;
  private StudentProfileRepository students;
  private StudentProgrammeEnrolmentRepository enrolments;
  private RegistrationSessionRepository registrations;
  private StudentRecordsIntegrationOutboxService outbox;
  private StudentIdentityCardService service;
  private StudentProfile student;
  private StudentProgrammeEnrolment enrolment;

  @Test
  void onlyLooksUpLatestCardForSelectedStudent() {
    UUID id = student.getId();
    when(cards.findTopByStudentIdAndDeletedAtIsNullOrderByCardVersionDesc(id))
        .thenReturn(java.util.Optional.empty());
    org.junit.jupiter.api.Assertions.assertTrue(
        new StudentIdentityCardController(service, null, null).latest(id).isEmpty());
    org.mockito.Mockito.verify(cards)
        .findTopByStudentIdAndDeletedAtIsNullOrderByCardVersionDesc(id);
  }

  @BeforeEach
  void setUp() {
    cards = mock(StudentIdentityCardRepository.class);
    events = mock(StudentIdentityCardEventRepository.class);
    students = mock(StudentProfileRepository.class);
    enrolments = mock(StudentProgrammeEnrolmentRepository.class);
    registrations = mock(RegistrationSessionRepository.class);
    outbox = mock(StudentRecordsIntegrationOutboxService.class);
    service =
        new StudentIdentityCardService(
            cards,
            events,
            students,
            enrolments,
            registrations,
            outbox,
            Clock.fixed(NOW, ZoneOffset.UTC));
    AcceptedOfferReadyForConversionEvent offer = offer();
    student = new StudentProfile("R260001A", offer);
    persisted(student);
    student.activate(NOW);
    enrolment = new StudentProgrammeEnrolment(student, offer);
    persisted(enrolment);
    enrolment.activate(NOW);
    when(students.findByUserIdAndDeletedAtIsNull(userId)).thenReturn(Optional.of(student));
    when(enrolments.findAllByStudentIdAndDeletedAtIsNullOrderByCommencementDateDesc(
            student.getId()))
        .thenReturn(List.of(enrolment));
    RegistrationSession confirmedRegistration = mock(RegistrationSession.class);
    when(confirmedRegistration.getStatus()).thenReturn(RegistrationStatus.CONFIRMED);
    when(confirmedRegistration.getOwningAcademicUnitCode()).thenReturn("CMP");
    when(confirmedRegistration.getOwningAcademicUnitName())
        .thenReturn("Faculty of Computer Engineering");
    when(registrations
            .findTopByStudentIdAndProgrammeEnrolmentIdAndStatusAndDeletedAtIsNullOrderByConfirmedAtDesc(
                student.getId(), enrolment.getId(), RegistrationStatus.CONFIRMED))
        .thenReturn(Optional.of(confirmedRegistration));
    when(cards.findTopByStudentIdAndDeletedAtIsNullOrderByCardVersionDesc(student.getId()))
        .thenReturn(Optional.empty());
    when(cards.saveAndFlush(any(StudentIdentityCard.class)))
        .thenAnswer(
            invocation -> {
              StudentIdentityCard card = invocation.getArgument(0);
              persisted(card);
              return card;
            });
    when(cards.save(any(StudentIdentityCard.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void requestRequiresAVerifiedPortraitBeforeAnyCardIsCreated() {
    assertThatThrownBy(() -> service.requestForUser(userId, "First issue"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("verified student portrait");
  }

  @Test
  void requestSnapshotsConfirmedRegistrationAndPublishesGenerationRequest() {
    UUID portraitId = UUID.randomUUID();
    student.linkVerifiedPhoto(portraitId);

    StudentIdentityCardSummary summary = service.requestForUser(userId, "First issue");

    assertThat(summary.studentNumber()).isEqualTo("R260001A");
    assertThat(summary.cardNumber()).isEqualTo("SID-R260001A-V1");
    assertThat(summary.status()).isEqualTo(StudentIdentityCardStatus.GENERATING);
    assertThat(summary.academicUnitCode()).isEqualTo("CMP");
    assertThat(summary.academicUnitName()).isEqualTo("Faculty of Computer Engineering");
    assertThat(summary.photoDocumentId()).isEqualTo(portraitId);
    assertThat(summary.issueDate()).isEqualTo(LocalDate.of(2026, 9, 2));
    assertThat(summary.expiryDate()).isEqualTo(LocalDate.of(2030, 9, 2));
    verify(events, times(2)).save(any(StudentIdentityCardEvent.class));
    verify(outbox).enqueueIdentityCardRequested(any(StudentIdentityCard.class));
  }

  @Test
  void requestRejectsAnActiveStudentWithoutCompletedRegistration() {
    student.linkVerifiedPhoto(UUID.randomUUID());
    when(registrations
            .findTopByStudentIdAndProgrammeEnrolmentIdAndStatusAndDeletedAtIsNullOrderByConfirmedAtDesc(
                student.getId(), enrolment.getId(), RegistrationStatus.CONFIRMED))
        .thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.requestForUser(userId, "First issue"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("completed registration");
  }

  @Test
  void issuedCardCanBeReportedLostAndAReplacementUsesTheNextVersion() {
    student.linkVerifiedPhoto(UUID.randomUUID());
    StudentIdentityCard first = requestedCard();
    when(cards.findByIdAndDeletedAtIsNull(first.getId())).thenReturn(Optional.of(first));
    service.markStored(first.getId(), 1, UUID.randomUUID(), NOW.plusSeconds(3));

    StudentIdentityCardSummary lost =
        service.reportUnavailableForUser(
            userId, first.getId(), StudentIdentityCardStatus.LOST, "Lost while travelling");
    assertThat(lost.status()).isEqualTo(StudentIdentityCardStatus.LOST);

    when(cards.existsByStudentIdAndStatusInAndDeletedAtIsNull(
            student.getId(),
            List.of(
                StudentIdentityCardStatus.REQUESTED,
                StudentIdentityCardStatus.GENERATING,
                StudentIdentityCardStatus.ISSUED)))
        .thenReturn(false);
    when(cards.findTopByStudentIdAndDeletedAtIsNullOrderByCardVersionDesc(student.getId()))
        .thenReturn(Optional.of(first));
    StudentIdentityCardSummary replacement =
        service.requestForUser(userId, "Replacement for lost card");
    assertThat(replacement.cardVersion()).isEqualTo(2);
    assertThat(replacement.cardNumber()).isEqualTo("SID-R260001A-V2");
    assertThat(first.getStatus()).isEqualTo(StudentIdentityCardStatus.REPLACED);
  }

  @Test
  void dueCardExpiresBeforeAReplacementIsRequested() {
    student.linkVerifiedPhoto(UUID.randomUUID());
    StudentIdentityCard first = requestedCard();
    when(cards.findByIdAndDeletedAtIsNull(first.getId())).thenReturn(Optional.of(first));
    service.markStored(first.getId(), 1, UUID.randomUUID(), NOW.plusSeconds(3));
    ReflectionTestUtils.setField(first, "expiryDate", LocalDate.of(2026, 9, 1));
    when(cards.findTopByStudentIdAndDeletedAtIsNullOrderByCardVersionDesc(student.getId()))
        .thenReturn(Optional.of(first));

    StudentIdentityCardSummary replacement =
        service.requestForUser(userId, "Replacement after expiry");

    assertThat(first.getStatus()).isEqualTo(StudentIdentityCardStatus.REPLACED);
    assertThat(replacement.cardVersion()).isEqualTo(2);
  }

  @Test
  void staffCanCancelPendingCardsAndRecordReprintsForIssuedCards() {
    student.linkVerifiedPhoto(UUID.randomUUID());
    StudentIdentityCard pending = requestedCard();
    when(cards.findByIdAndDeletedAtIsNull(pending.getId())).thenReturn(Optional.of(pending));

    StudentIdentityCardSummary cancelled =
        service.cancel(pending.getId(), "Portrait must be corrected", UUID.randomUUID());
    assertThat(cancelled.status()).isEqualTo(StudentIdentityCardStatus.CANCELLED);

    StudentIdentityCard issued = requestedCard();
    when(cards.findByIdAndDeletedAtIsNull(issued.getId())).thenReturn(Optional.of(issued));
    service.markStored(issued.getId(), 1, UUID.randomUUID(), NOW.plusSeconds(3));
    StudentIdentityCardSummary reprinted =
        service.recordReprint(issued.getId(), "Damaged card reprint", UUID.randomUUID());
    assertThat(reprinted.status()).isEqualTo(StudentIdentityCardStatus.ISSUED);
  }

  private StudentIdentityCard requestedCard() {
    service.requestForUser(userId, "First issue");
    var captor = org.mockito.ArgumentCaptor.forClass(StudentIdentityCard.class);
    verify(cards, atLeastOnce()).saveAndFlush(captor.capture());
    return captor.getAllValues().getLast();
  }

  private AcceptedOfferReadyForConversionEvent offer() {
    return new AcceptedOfferReadyForConversionEvent(
        UUID.randomUUID(),
        AcceptedOfferReadyForConversionEvent.CURRENT_SCHEMA_VERSION,
        NOW,
        UUID.randomUUID(),
        "APP-2026-1",
        UUID.randomUUID(),
        "OFR-2026-1",
        UUID.randomUUID(),
        userId,
        "APL-2026-1",
        "LOCAL",
        "Tariro",
        "Moyo",
        "tariro@example.test",
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        "BSC-COMP",
        "BSc Computer Science",
        UUID.randomUUID(),
        LocalDate.of(2026, 8, 1));
  }

  private static void persisted(Object entity) {
    if (ReflectionTestUtils.getField(entity, "id") == null) {
      ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
    }
  }
}
