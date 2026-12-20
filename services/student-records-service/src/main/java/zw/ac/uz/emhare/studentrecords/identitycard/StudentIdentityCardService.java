package zw.ac.uz.emhare.studentrecords.identitycard;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProgrammeEnrolmentRepository;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCard;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCardEvent;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCardEventType;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCardStatus;
import zw.ac.uz.emhare.studentrecords.identitycard.infrastructure.persistence.StudentIdentityCardEventRepository;
import zw.ac.uz.emhare.studentrecords.identitycard.infrastructure.persistence.StudentIdentityCardRepository;
import zw.ac.uz.emhare.studentrecords.integration.StudentRecordsIntegrationOutboxService;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationStatus;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationSessionRepository;

/** Governs official card requests and append-only loss/theft evidence. @author Tinashe K */
@Service
public class StudentIdentityCardService {
  private static final List<StudentIdentityCardStatus> CURRENT_STATUSES =
      List.of(
          StudentIdentityCardStatus.REQUESTED,
          StudentIdentityCardStatus.GENERATING,
          StudentIdentityCardStatus.ISSUED);
  private final StudentIdentityCardRepository cardRepository;
  private final StudentIdentityCardEventRepository eventRepository;
  private final StudentProfileRepository studentRepository;
  private final StudentProgrammeEnrolmentRepository enrolmentRepository;
  private final RegistrationSessionRepository registrationRepository;
  private final StudentRecordsIntegrationOutboxService outboxService;
  private final Clock clock;

  public StudentIdentityCardService(
      StudentIdentityCardRepository cardRepository,
      StudentIdentityCardEventRepository eventRepository,
      StudentProfileRepository studentRepository,
      StudentProgrammeEnrolmentRepository enrolmentRepository,
      RegistrationSessionRepository registrationRepository,
      StudentRecordsIntegrationOutboxService outboxService,
      Clock clock) {
    this.cardRepository = cardRepository;
    this.eventRepository = eventRepository;
    this.studentRepository = studentRepository;
    this.enrolmentRepository = enrolmentRepository;
    this.registrationRepository = registrationRepository;
    this.outboxService = outboxService;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public List<StudentIdentityCardSummary> latest(UUID studentId) {
    return cardRepository
        .findTopByStudentIdAndDeletedAtIsNullOrderByCardVersionDesc(studentId)
        .stream()
        .map(StudentIdentityCardSummary::from)
        .toList();
  }

  @Transactional(readOnly = true)
  public List<StudentIdentityCardSummary> listForUser(UUID userId) {
    StudentProfile student = requireStudentForUser(userId);
    return cardRepository
        .findAllByStudentIdAndDeletedAtIsNullOrderByCardVersionDesc(student.getId())
        .stream()
        .map(StudentIdentityCardSummary::from)
        .toList();
  }

  @Transactional
  public StudentIdentityCardSummary requestForUser(UUID userId, String reason) {
    StudentProfile student = requireStudentForUser(userId);
    return request(student, reason, userId);
  }

  @Transactional
  public StudentIdentityCardSummary requestForStudent(
      UUID studentId, String reason, UUID actorUserId) {
    StudentProfile student =
        studentRepository
            .findByIdAndDeletedAtIsNull(studentId)
            .orElseThrow(() -> new IllegalArgumentException("Student record was not found."));
    return request(student, reason, actorUserId);
  }

  @Transactional
  public StudentIdentityCardSummary reportUnavailableForUser(
      UUID userId, UUID cardId, StudentIdentityCardStatus status, String reason) {
    StudentProfile student = requireStudentForUser(userId);
    StudentIdentityCard card = requireCard(cardId);
    if (!card.getStudent().getId().equals(student.getId())) {
      throw new org.springframework.security.access.AccessDeniedException(
          "The identity card does not belong to this student.");
    }
    StudentIdentityCardStatus previousStatus = card.getStatus();
    card.reportUnavailable(status, reason, userId);
    eventRepository.save(
        new StudentIdentityCardEvent(
            card,
            status == StudentIdentityCardStatus.LOST
                ? StudentIdentityCardEventType.LOSS
                : StudentIdentityCardEventType.THEFT,
            previousStatus,
            status,
            reason,
            userId,
            clock.instant()));
    return StudentIdentityCardSummary.from(cardRepository.save(card));
  }

  @Transactional
  public void markStored(
      UUID cardId, int cardVersion, UUID generatedDocumentId, java.time.Instant storedAt) {
    StudentIdentityCard card = requireCard(cardId);
    if (card.getCardVersion() != cardVersion) {
      throw new IllegalStateException("Stored identity-card version does not match its request.");
    }
    if (generatedDocumentId != null && generatedDocumentId.equals(card.getGeneratedDocumentId())) {
      return;
    }
    StudentIdentityCardStatus previousStatus = card.getStatus();
    card.markIssued(generatedDocumentId, storedAt);
    eventRepository.save(
        new StudentIdentityCardEvent(
            card,
            StudentIdentityCardEventType.ISSUE,
            previousStatus,
            StudentIdentityCardStatus.ISSUED,
            card.getStatusReason(),
            null,
            storedAt));
    cardRepository.save(card);
  }

  @Transactional
  public StudentIdentityCardSummary cancel(UUID cardId, String reason, UUID actorUserId) {
    StudentIdentityCard card = requireCard(cardId);
    StudentIdentityCardStatus previousStatus = card.getStatus();
    card.cancel(reason, actorUserId);
    eventRepository.save(
        new StudentIdentityCardEvent(
            card,
            StudentIdentityCardEventType.CANCELLATION,
            previousStatus,
            StudentIdentityCardStatus.CANCELLED,
            reason,
            actorUserId,
            clock.instant()));
    return StudentIdentityCardSummary.from(cardRepository.save(card));
  }

  @Transactional
  public StudentIdentityCardSummary recordReprint(UUID cardId, String reason, UUID actorUserId) {
    StudentIdentityCard card = requireCard(cardId);
    card.requireIssuedForReprint(reason, actorUserId);
    eventRepository.save(
        new StudentIdentityCardEvent(
            card,
            StudentIdentityCardEventType.REPRINT,
            StudentIdentityCardStatus.ISSUED,
            StudentIdentityCardStatus.ISSUED,
            reason,
            actorUserId,
            clock.instant()));
    return StudentIdentityCardSummary.from(card);
  }

  @Scheduled(cron = "${emhare.identity-cards.expiry-cron:0 5 0 * * *}")
  @Transactional
  public void expireDueCards() {
    LocalDate today = LocalDate.now(clock);
    cardRepository
        .findAllByStatusAndExpiryDateBeforeAndDeletedAtIsNull(
            StudentIdentityCardStatus.ISSUED, today)
        .forEach(card -> expire(card, clock.instant()));
  }

  private StudentIdentityCardSummary request(
      StudentProfile student, String reason, UUID actorUserId) {
    if (student.getPhotoDocumentId() == null) {
      throw new IllegalStateException(
          "Link a verified student portrait before requesting an identity card.");
    }
    StudentProgrammeEnrolment activeEnrolment =
        enrolmentRepository
            .findAllByStudentIdAndDeletedAtIsNullOrderByCommencementDateDesc(student.getId())
            .stream()
            .filter(StudentProgrammeEnrolment::isActive)
            .findFirst()
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "An active programme enrolment is required for an identity card."));
    RegistrationSession confirmedRegistration =
        registrationRepository
            .findTopByStudentIdAndProgrammeEnrolmentIdAndStatusAndDeletedAtIsNullOrderByConfirmedAtDesc(
                student.getId(), activeEnrolment.getId(), RegistrationStatus.CONFIRMED)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "A completed registration is required for an identity card."));
    LocalDate issueDate = LocalDate.now(clock);
    var previousCard =
        cardRepository.findTopByStudentIdAndDeletedAtIsNullOrderByCardVersionDesc(student.getId());
    previousCard.ifPresent(
        card -> preparePreviousCardForReplacement(card, reason, actorUserId, issueDate));
    int cardVersion = previousCard.map(card -> card.getCardVersion() + 1).orElse(1);
    StudentIdentityCard card =
        cardRepository.saveAndFlush(
            new StudentIdentityCard(
                student,
                activeEnrolment,
                confirmedRegistration.getOwningAcademicUnitCode(),
                confirmedRegistration.getOwningAcademicUnitName(),
                cardVersion,
                reason,
                actorUserId,
                clock.instant(),
                issueDate,
                issueDate.plusYears(4)));
    eventRepository.save(
        new StudentIdentityCardEvent(
            card,
            StudentIdentityCardEventType.REQUEST,
            null,
            StudentIdentityCardStatus.REQUESTED,
            reason,
            actorUserId,
            clock.instant()));
    card.markGenerating();
    eventRepository.save(
        new StudentIdentityCardEvent(
            card,
            StudentIdentityCardEventType.GENERATION,
            StudentIdentityCardStatus.REQUESTED,
            StudentIdentityCardStatus.GENERATING,
            card.getStatusReason(),
            actorUserId,
            clock.instant()));
    cardRepository.save(card);
    outboxService.enqueueIdentityCardRequested(card);
    return StudentIdentityCardSummary.from(card);
  }

  private void preparePreviousCardForReplacement(
      StudentIdentityCard previousCard,
      String replacementReason,
      UUID actorUserId,
      LocalDate issueDate) {
    if (previousCard.getStatus() == StudentIdentityCardStatus.ISSUED
        && previousCard.getExpiryDate().isBefore(issueDate)) {
      expire(previousCard, clock.instant());
    }
    if (CURRENT_STATUSES.contains(previousCard.getStatus())) {
      throw new IllegalStateException("The student already has a current identity card.");
    }
    if (previousCard.getStatus() == StudentIdentityCardStatus.LOST
        || previousCard.getStatus() == StudentIdentityCardStatus.STOLEN
        || previousCard.getStatus() == StudentIdentityCardStatus.EXPIRED) {
      StudentIdentityCardStatus previousStatus = previousCard.getStatus();
      previousCard.markReplaced(replacementReason);
      eventRepository.save(
          new StudentIdentityCardEvent(
              previousCard,
              StudentIdentityCardEventType.REPLACEMENT,
              previousStatus,
              StudentIdentityCardStatus.REPLACED,
              replacementReason,
              actorUserId,
              clock.instant()));
      cardRepository.save(previousCard);
    }
  }

  private void expire(StudentIdentityCard card, java.time.Instant expiredAt) {
    StudentIdentityCardStatus previousStatus = card.getStatus();
    card.expire(expiredAt);
    eventRepository.save(
        new StudentIdentityCardEvent(
            card,
            StudentIdentityCardEventType.EXPIRY,
            previousStatus,
            StudentIdentityCardStatus.EXPIRED,
            card.getStatusReason(),
            null,
            expiredAt));
    cardRepository.save(card);
  }

  private StudentProfile requireStudentForUser(UUID userId) {
    return studentRepository
        .findByUserIdAndDeletedAtIsNull(userId)
        .orElseThrow(
            () ->
                new IllegalArgumentException(
                    "No student record is linked to the authenticated user."));
  }

  private StudentIdentityCard requireCard(UUID cardId) {
    return cardRepository
        .findByIdAndDeletedAtIsNull(cardId)
        .orElseThrow(() -> new IllegalArgumentException("Student identity card was not found."));
  }
}
