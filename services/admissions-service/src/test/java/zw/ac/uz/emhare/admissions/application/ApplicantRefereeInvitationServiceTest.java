package zw.ac.uz.emhare.admissions.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.test.util.ReflectionTestUtils;
import zw.ac.uz.emhare.admissions.application.command.SubmitReferenceCommand;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionCycle;
import zw.ac.uz.emhare.admissions.domain.model.Applicant;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantReferee;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantRefereeInvitation;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantRefereeInvitation.Recommendation;
import zw.ac.uz.emhare.admissions.domain.model.Application;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationStatus;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;
import zw.ac.uz.emhare.admissions.domain.model.RefereeVerificationStatus;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicantRefereeInvitationRepository;
import zw.ac.uz.emhare.admissions.integration.AdmissionsIntegrationOutboxService;
import zw.ac.uz.emhare.admissions.integration.DocumentsReportingClient.UploadedDocumentSnapshot;

/**
 * @author Tinashe K
 */
@ExtendWith(MockitoExtension.class)
class ApplicantRefereeInvitationServiceTest {

  @Mock private ApplicantRefereeInvitationRepository invitationRepository;

  @Mock private AdmissionsIntegrationOutboxService integrationOutboxService;

  @Mock
  private zw.ac.uz.emhare.admissions.integration.http.ConfidentialReferenceStorageHttpService
      storage;

  private ApplicantRefereeInvitationService service;
  private Application application;
  private ApplicantReferee referee;
  private final Instant now = Instant.parse("2027-01-15T10:00:00Z");

  @BeforeEach
  void setUp() {
    service =
        new ApplicantRefereeInvitationService(
            invitationRepository,
            integrationOutboxService,
            Clock.fixed(now, ZoneOffset.UTC),
            storage,
            "http://localhost:3001/");
    application = application();
    referee =
        new ApplicantReferee(
            application.getApplicant(),
            "Dr Tariro Dube",
            "Dr",
            "UZ",
            "Dean",
            "tariro.dube@example.test",
            "+263771000000");
    ReflectionTestUtils.setField(referee, "id", UUID.randomUUID());
  }

  @Test
  void issueInvitationStoresOnlyTokenHashAndQueuesSecureReferenceRequest() {
    when(invitationRepository
            .findAllByApplicationIdAndRefereeIdAndDeletedAtIsNullOrderByCreatedAtDesc(
                application.getId(), referee.getId()))
        .thenReturn(List.of());
    when(invitationRepository.saveAndFlush(any(ApplicantRefereeInvitation.class)))
        .thenAnswer(
            invocation -> {
              ApplicantRefereeInvitation invitation = invocation.getArgument(0);
              ReflectionTestUtils.setField(invitation, "id", UUID.randomUUID());
              return invitation;
            });

    ApplicantRefereeInvitation invitation = service.issueInvitation(application, referee);

    ArgumentCaptor<String> responseUrl = ArgumentCaptor.forClass(String.class);
    verify(integrationOutboxService)
        .enqueueRefereeReferenceRequest(
            eq(application),
            eq(referee),
            eq(invitation.getId()),
            responseUrl.capture(),
            eq(invitation.getExpiresAt()));
    String rawToken = responseUrl.getValue().substring(responseUrl.getValue().lastIndexOf('/') + 1);
    assertEquals(ApplicantRefereeInvitation.Status.SENT, invitation.getStatus());
    assertEquals(now.plusSeconds(30L * 24 * 60 * 60), invitation.getExpiresAt());
    assertEquals(64, invitation.getTokenHash().length());
    assertFalse(invitation.getTokenHash().contains(rawToken));
    assertNotEquals(rawToken, invitation.getTokenHash());
  }

  @Test
  void publicTokenCanBeOpenedAndSubmittedOnlyOnce() {
    ApplicantRefereeInvitation invitation =
        new ApplicantRefereeInvitation(
            application, referee, "stored-hash", "token-hint", now, now.plusSeconds(86400), 1);
    String rawToken = "public-reference-token";
    when(invitationRepository.findByTokenHashAndDeletedAtIsNull(any(String.class)))
        .thenReturn(Optional.of(invitation));

    var opened = service.openReferenceRequest(rawToken);
    var submitted =
        service.submitReference(
            rawToken,
            new SubmitReferenceCommand(
                "Line manager",
                4,
                Recommendation.STRONGLY_RECOMMEND,
                "The applicant demonstrates strong judgement, leadership and readiness for postgraduate study.",
                true));

    assertEquals("OPENED", opened.status());
    assertEquals("SUBMITTED", submitted.status());
    assertEquals(now, submitted.submittedAt());
    assertEquals(Recommendation.STRONGLY_RECOMMEND, invitation.getRecommendation());
    assertThrows(
        IllegalStateException.class,
        () ->
            service.submitReference(
                rawToken,
                new SubmitReferenceCommand(
                    "Line manager",
                    4,
                    Recommendation.RECOMMEND,
                    "A duplicate response must not be accepted.",
                    true)));
  }

  @Test
  void countsOnlyTheLatestSubmittedResponseForEachRefereeInTheCurrentApplication() {
    ApplicantReferee secondReferee =
        new ApplicantReferee(
            application.getApplicant(),
            "Prof Rudo Ncube",
            "Prof",
            "UZ",
            "Director",
            "rudo.ncube@example.test",
            "+263772000000");
    ReflectionTestUtils.setField(secondReferee, "id", UUID.randomUUID());
    ApplicantRefereeInvitation previouslySubmitted =
        new ApplicantRefereeInvitation(
            application,
            referee,
            "old-hash",
            "old",
            now.minusSeconds(100),
            now.plusSeconds(86400),
            1);
    previouslySubmitted.submit(
        "Line manager",
        3,
        Recommendation.RECOMMEND,
        "This older response was replaced by a new current invitation.",
        true,
        now.minusSeconds(50));
    ApplicantRefereeInvitation replacement =
        new ApplicantRefereeInvitation(
            application, referee, "new-hash", "new", now, now.plusSeconds(86400), 2);
    ApplicantRefereeInvitation submittedCurrent =
        new ApplicantRefereeInvitation(
            application, secondReferee, "second-hash", "second", now, now.plusSeconds(86400), 1);
    submittedCurrent.submit(
        "Academic supervisor",
        5,
        Recommendation.STRONGLY_RECOMMEND,
        "This is the current completed confidential response.",
        true,
        now);
    when(invitationRepository.currentInvitations(application.getId()))
        .thenReturn(List.of(replacement, previouslySubmitted, submittedCurrent));

    long submittedReferences = service.countCurrentSubmittedReferences(application.getId());

    assertEquals(1, submittedReferences);
    // Simulate an imported response missing the letter required by the application snapshot.
    ReflectionTestUtils.setField(application, "referenceLetterRequired", true);
    assertEquals(0, service.countCurrentSubmittedReferences(application.getId()));
  }

  @Test
  void aRouteCanRequireAConfidentialLetterWithoutChangingEarlierCases() {
    var route = application.getApplicationType();
    route.setReferenceLetterRequired(true);
    var newCase =
        new Application(
            application.getAdmissionCycle(), application.getApplicant(), route, "M-2", false);
    var invitation =
        new ApplicantRefereeInvitation(
            newCase, referee, "stored", "hint", now, now.plusSeconds(86400), 1);
    var letter = UUID.randomUUID();
    assertThrows(
        IllegalStateException.class,
        () -> invitation.submit("Tutor", 2, Recommendation.RECOMMEND, "Confidential", true, now));
    invitation.attachLetter(letter, "reference.pdf", now);
    invitation.submit("Tutor", 2, Recommendation.RECOMMEND, "Confidential", true, now);
    assertEquals(letter, invitation.getLetterDocumentId());
    assertTrue(invitation.countsTowardsRequirement());
    assertThrows(
        IllegalStateException.class,
        () -> invitation.attachLetter(UUID.randomUUID(), "other.pdf", now));
    assertFalse(application.isReferenceLetterRequired());
  }

  @Test
  void onlyAReceiptForTheCurrentInvitationCanBeAttachedAndRejectedResponsesStopCounting() {
    var invitation =
        new ApplicantRefereeInvitation(
            application, referee, "hash", "hint", now, now.plusSeconds(86400), 1);
    UUID invitationId = UUID.randomUUID();
    UUID documentId = UUID.randomUUID();
    UUID reviewer = UUID.randomUUID();
    ReflectionTestUtils.setField(invitation, "id", invitationId);
    var resource = new org.springframework.core.io.ByteArrayResource(new byte[] {1});
    var receipt =
        org.mockito.Mockito.mock(
            zw.ac.uz.emhare.admissions.integration.DocumentsReportingClient.UploadedDocumentSnapshot
                .class);
    when(invitationRepository.findByTokenHashAndDeletedAtIsNull(any()))
        .thenReturn(Optional.of(invitation));
    when(invitationRepository.currentInvitations(application.getId()))
        .thenReturn(List.of(invitation));
    when(storage.upload(invitationId, resource)).thenReturn(receipt);
    when(receipt.id()).thenReturn(documentId);
    when(receipt.ownerId()).thenReturn(UUID.randomUUID(), invitationId);
    assertThrows(IllegalStateException.class, () -> service.uploadLetter("token", resource));
    when(receipt.ownerType()).thenReturn("REFEREE_INVITATION");
    when(receipt.documentTypeCode()).thenReturn("REFERENCE_LETTER");
    when(receipt.originalFileName()).thenReturn("ref.pdf");
    assertEquals("ref.pdf", service.uploadLetter("token", resource).letterFileName());
    invitation.submit("Tutor", 2, Recommendation.RECOMMEND, "Response", true, now);
    var rejected = zw.ac.uz.emhare.admissions.domain.model.RefereeVerificationStatus.REJECTED;
    assertThrows(
        IllegalStateException.class,
        () ->
            service.review(application.getId(), UUID.randomUUID(), 0, rejected, "note", reviewer));
    assertThrows(
        IllegalStateException.class,
        () -> service.review(application.getId(), invitationId, 1, rejected, "note", reviewer));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.review(application.getId(), invitationId, 0, rejected, "   ", reviewer));
    assertThrows(
        IllegalStateException.class, () -> service.followUp(application.getId(), invitationId, 0));
    service.review(
        application.getId(),
        invitationId,
        0,
        rejected,
        "Document belongs to another person",
        reviewer);
    assertEquals(0, service.countCurrentSubmittedReferences(application.getId()));
    assertEquals(reviewer, invitation.getReviewedByUserId());
    assertEquals(now, invitation.getReviewedAt());
    assertThrows(
        IllegalStateException.class,
        () -> service.review(application.getId(), invitationId, 0, rejected, "note", reviewer));
    assertThrows(IllegalStateException.class, () -> service.uploadLetter("token", resource));
  }

  private ApplicantRefereeInvitation currentInvitation(Instant expiresAt) {
    var invitation =
        new ApplicantRefereeInvitation(
            application, referee, "stored", "hint", now.minusSeconds(5), expiresAt, 1);
    ReflectionTestUtils.setField(invitation, "id", UUID.randomUUID());
    return invitation;
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"  "})
  void missingInvitationTokensDoNotReachStorageOrTheRepository(String token) {
    assertThrows(IllegalArgumentException.class, () -> service.openReferenceRequest(token));
    verifyNoInteractions(invitationRepository, storage);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void expiredAndWithdrawnInvitationsCannotBeOpenedOrUsedForLettersOrResponses(boolean expired) {
    var invitation = currentInvitation(expired ? now : now.plusSeconds(60));
    if (!expired) {
      invitation.markOpened(now.minusSeconds(1));
      when(invitationRepository
              .findAllByApplicationIdAndRefereeIdAndDeletedAtIsNullOrderByCreatedAtDesc(
                  application.getId(), referee.getId()))
          .thenReturn(List.of(invitation));
      service.revokeInvitations(application.getId(), referee.getId());
    }
    when(invitationRepository.findByTokenHashAndDeletedAtIsNull(any()))
        .thenReturn(Optional.of(invitation));
    assertThrows(IllegalStateException.class, () -> service.openReferenceRequest("token"));
    assertThrows(
        IllegalStateException.class,
        () -> service.uploadLetter("token", new ByteArrayResource(new byte[] {1})));
    assertThrows(
        IllegalStateException.class,
        () ->
            service.submitReference(
                "token",
                new SubmitReferenceCommand(
                    "Tutor", 2, Recommendation.RECOMMEND, "Response", true)));
    assertEquals(
        expired
            ? ApplicantRefereeInvitation.Status.EXPIRED
            : ApplicantRefereeInvitation.Status.REVOKED,
        invitation.getStatus());
    verifyNoInteractions(storage);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"no receipt", "no document ID", "wrong owner type", "wrong document type"})
  void incompleteOrMisclassifiedStorageReceiptsCannotAttachALetter(String problem) {
    var invitation = currentInvitation(now.plusSeconds(60));
    var file = new ByteArrayResource(new byte[] {1});
    when(invitationRepository.findByTokenHashAndDeletedAtIsNull(any()))
        .thenReturn(Optional.of(invitation));
    when(invitationRepository.currentInvitations(application.getId()))
        .thenReturn(List.of(invitation));
    if (!problem.equals("no receipt")) {
      var receipt = org.mockito.Mockito.mock(UploadedDocumentSnapshot.class);
      when(storage.upload(invitation.getId(), file)).thenReturn(receipt);
      if (!problem.equals("no document ID")) {
        when(receipt.id()).thenReturn(UUID.randomUUID());
        when(receipt.ownerId()).thenReturn(invitation.getId());
        when(receipt.ownerType())
            .thenReturn(problem.equals("wrong owner type") ? "APPLICATION" : "REFEREE_INVITATION");
        if (problem.equals("wrong document type"))
          when(receipt.documentTypeCode()).thenReturn("NATIONAL_ID");
      }
    }
    assertThrows(IllegalStateException.class, () -> service.uploadLetter("token", file));
    assertNull(invitation.getLetterDocumentId());
  }

  @ParameterizedTest
  @CsvSource({
    "Tutor,-1,Response,true",
    "Tutor,101,Response,true",
    "Tutor,2,Response,false",
    ",2,Response,true",
    "Tutor,2,'',true"
  })
  void incompleteResponsesLeaveTheInvitationOpenAndDoNotCount(
      String relationship, int yearsKnown, String comments, boolean declared) {
    var invitation = currentInvitation(now.plusSeconds(60));
    when(invitationRepository.findByTokenHashAndDeletedAtIsNull(any()))
        .thenReturn(Optional.of(invitation));
    service.openReferenceRequest("token");
    service.openReferenceRequest("token");
    assertThrows(
        IllegalArgumentException.class,
        () ->
            service.submitReference(
                "token",
                new SubmitReferenceCommand(
                    relationship, yearsKnown, Recommendation.RECOMMEND, comments, declared)));
    assertEquals(ApplicantRefereeInvitation.Status.OPENED, invitation.getStatus());
    assertNull(invitation.getSubmittedAt());
    assertFalse(invitation.countsTowardsRequirement());
  }

  @Test
  void staffCanFollowUpAMissingRequiredLetterOnADraftOnly() {
    var invitation = currentInvitation(now.plusSeconds(60));
    invitation.submit("Tutor", 2, Recommendation.RECOMMEND, "Response", true, now);
    ReflectionTestUtils.setField(application, "referenceLetterRequired", true);
    when(invitationRepository.currentInvitations(application.getId()))
        .thenReturn(List.of(invitation));
    ReflectionTestUtils.setField(application, "status", ApplicationStatus.SUBMITTED);
    assertThrows(
        IllegalStateException.class,
        () -> service.followUp(application.getId(), invitation.getId(), 0));
    verifyNoInteractions(integrationOutboxService);
    ReflectionTestUtils.setField(application, "status", ApplicationStatus.DRAFT);
    when(invitationRepository
            .findAllByApplicationIdAndRefereeIdAndDeletedAtIsNullOrderByCreatedAtDesc(
                application.getId(), referee.getId()))
        .thenReturn(List.of(invitation));
    when(invitationRepository.saveAndFlush(any(ApplicantRefereeInvitation.class)))
        .thenAnswer(
            call -> {
              ApplicantRefereeInvitation replacement = call.getArgument(0);
              ReflectionTestUtils.setField(replacement, "id", UUID.randomUUID());
              return replacement;
            });
    service.followUp(application.getId(), invitation.getId(), 0);
    var replacement = ArgumentCaptor.forClass(ApplicantRefereeInvitation.class);
    verify(invitationRepository).saveAndFlush(replacement.capture());
    assertEquals(2, replacement.getValue().getSendCount());
    assertFalse(replacement.getValue().countsTowardsRequirement());
    verify(integrationOutboxService)
        .enqueueRefereeReferenceRequest(
            eq(application), eq(referee), eq(replacement.getValue().getId()), any(), any());
  }

  @Test
  void verificationRecordsTheReviewerWithoutRequiringANoteAndRejectionRequiresADraft() {
    var invitation = currentInvitation(now.plusSeconds(60));
    var reviewer = UUID.randomUUID();
    when(invitationRepository.currentInvitations(application.getId()))
        .thenReturn(List.of(invitation));
    assertThrows(
        IllegalStateException.class,
        () ->
            service.review(
                application.getId(),
                invitation.getId(),
                0,
                RefereeVerificationStatus.VERIFIED,
                null,
                reviewer));
    invitation.submit("Tutor", 2, Recommendation.RECOMMEND, "Response", true, now);
    assertThrows(
        IllegalArgumentException.class,
        () ->
            service.review(
                application.getId(),
                invitation.getId(),
                0,
                RefereeVerificationStatus.PENDING,
                "Pending",
                reviewer));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            service.review(
                application.getId(),
                invitation.getId(),
                0,
                RefereeVerificationStatus.REJECTED,
                "x".repeat(1001),
                reviewer));
    ReflectionTestUtils.setField(application, "status", ApplicationStatus.SUBMITTED);
    assertThrows(
        IllegalStateException.class,
        () ->
            service.review(
                application.getId(),
                invitation.getId(),
                0,
                RefereeVerificationStatus.REJECTED,
                "Needs replacement",
                reviewer));
    service.review(
        application.getId(),
        invitation.getId(),
        0,
        RefereeVerificationStatus.VERIFIED,
        null,
        reviewer);
    assertEquals(RefereeVerificationStatus.VERIFIED, invitation.getReviewDecision());
    assertEquals(reviewer, invitation.getReviewedByUserId());
    assertEquals(now, invitation.getReviewedAt());
    assertTrue(invitation.countsTowardsRequirement());
  }

  private Application application() {
    AdmissionCycle cycle =
        new AdmissionCycle(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "MBA-2027",
            "MBA 2027 Intake",
            now.minusSeconds(3600),
            now.plusSeconds(86400));
    ApplicationType type = new ApplicationType("POSTGRAD", "Masters and MBA", true, true);
    Applicant applicant =
        new Applicant(
            UUID.randomUUID(), "APP-0001", "LOCAL", "Nyasha", "Moyo", "nyasha@example.test");
    Application value = new Application(cycle, applicant, type, "EMH-MBA-0001", false);
    ReflectionTestUtils.setField(value, "id", UUID.randomUUID());
    return value;
  }
}
