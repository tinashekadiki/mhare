package zw.ac.uz.emhare.admissions.application;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionCycle;
import zw.ac.uz.emhare.admissions.domain.model.Applicant;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantQualificationSitting;
import zw.ac.uz.emhare.admissions.domain.model.Application;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationDocument;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationProgrammeChoice;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeDocumentRequirement;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeSelectionSnapshot;
import zw.ac.uz.emhare.admissions.domain.model.QualificationAwardType;
import zw.ac.uz.emhare.admissions.domain.model.QualificationLevel;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicantIdentityNameCorrectionRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicantQualificationSittingRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationDocumentRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationDocumentRequirementSnapshotRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationProgrammeChoiceRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeDocumentRequirementCategoryRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeDocumentRequirementRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeRepository;
import zw.ac.uz.emhare.admissions.integration.AdmissionsIntegrationOutboxService;
import zw.ac.uz.emhare.admissions.integration.DocumentsReportingClient;
import zw.ac.uz.emhare.common.messaging.DocumentVerificationChangedEvent;

/**
 * @author Tinashe K
 */
@ExtendWith(MockitoExtension.class)
class AdmissionsDocumentServiceTest {
  @Mock private ApplicationRepository applicationRepository;
  @Mock private ApplicationTypeRepository applicationTypeRepository;
  @Mock private ApplicationTypeDocumentRequirementRepository requirementRepository;
  @Mock private ApplicationDocumentRequirementSnapshotRepository requirementSnapshotRepository;
  @Mock private ApplicationTypeDocumentRequirementCategoryRepository requirementCategoryRepository;

  @Mock
  private zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicantEmploymentHistoryRepository
      employmentRepository;

  @Mock private ApplicationDocumentRepository documentRepository;
  @Mock private ApplicantQualificationSittingRepository qualificationSittingRepository;
  @Mock private ApplicantIdentityNameCorrectionRepository identityNameCorrectionRepository;
  @Mock private ApplicationProgrammeChoiceRepository programmeChoiceRepository;
  @Mock private DocumentsReportingClient documentsReportingClient;
  @Mock private AdmissionsIntegrationOutboxService integrationOutboxService;

  private AdmissionsDocumentService service;
  private Application application;
  private ApplicationType applicationType;
  private ApplicationTypeDocumentRequirement requirement;
  private final Instant now = Instant.parse("2027-01-15T10:00:00Z");

  @BeforeEach
  void setUp() {
    service =
        new AdmissionsDocumentService(
            applicationRepository,
            applicationTypeRepository,
            requirementRepository,
            requirementSnapshotRepository,
            requirementCategoryRepository,
            documentRepository,
            employmentRepository,
            qualificationSittingRepository,
            identityNameCorrectionRepository,
            programmeChoiceRepository,
            documentsReportingClient,
            integrationOutboxService,
            Clock.fixed(now, ZoneOffset.UTC));
    applicationType = new ApplicationType("UNDERGRAD", "Undergraduate", false, false);
    ReflectionTestUtils.setField(applicationType, "id", UUID.randomUUID());
    Applicant applicant =
        new Applicant(
            UUID.randomUUID(), "APP-0001", "LOCAL", "Nyasha", "Moyo", "nyasha@example.test");
    AdmissionCycle cycle =
        new AdmissionCycle(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "2027-AUG",
            "August 2027",
            now.minusSeconds(3600),
            now.plusSeconds(86400));
    application = new Application(cycle, applicant, applicationType, "EMH-2027-0001", false);
    ReflectionTestUtils.setField(application, "id", UUID.randomUUID());
    requirement =
        new ApplicationTypeDocumentRequirement(
            applicationType, "NATIONAL_ID", "National identity document", true, 1);
    ReflectionTestUtils.setField(requirement, "id", UUID.randomUUID());
  }

  @Test
  void workEvidenceBelongsToASpecificEmployerAndApplication() {
    var job =
        new zw.ac.uz.emhare.admissions.domain.model.ApplicantEmploymentHistory(
            application.getApplicant(),
            "Regional Hospital",
            "Technician",
            java.time.LocalDate.parse("2020-03-01"),
            null,
            true,
            "Laboratory support");
    var jobId = UUID.randomUUID();
    ReflectionTestUtils.setField(job, "id", jobId);
    String code = "EMPLOYMENT_RECORD_" + jobId.toString().toUpperCase(java.util.Locale.ROOT);
    var uploaded = qualificationDocument(UUID.randomUUID(), code, "PENDING");
    when(employmentRepository.findAllByApplicantIdAndDeletedAtIsNullOrderByStartedOnDesc(
            application.getApplicant().getId()))
        .thenReturn(List.of(job));
    when(applicationRepository.findById(application.getId())).thenReturn(Optional.of(application));
    when(documentsReportingClient.getUploadedDocument(uploaded.id())).thenReturn(uploaded);
    service.linkApplicantDocument(
        application.getId(), application.getApplicant().getUserId(), uploaded.id(), code);
    var saved = org.mockito.ArgumentCaptor.forClass(ApplicationDocument.class);
    verify(documentRepository).saveAndFlush(saved.capture());
    assertEquals(code, saved.getValue().getRequirementCode());
    assertEquals(application, saved.getValue().getApplication());
    when(documentRepository
            .findAllByApplicationIdAndCurrentTrueAndDeletedAtIsNullOrderByRequirementCodeAsc(
                application.getId()))
        .thenReturn(List.of(saved.getValue()));
    var entry =
        service.staffRegister(application.getId()).requirements().stream()
            .filter(row -> code.equals(row.requirementCode()))
            .findFirst()
            .orElseThrow();
    assertTrue(entry.requirementName().contains("Regional Hospital"));
    assertEquals(uploaded.id(), entry.documentId());
    assertFalse(entry.required());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            service.linkApplicantDocument(
                application.getId(),
                application.getApplicant().getUserId(),
                uploaded.id(),
                "EMPLOYMENT_RECORD_" + UUID.randomUUID()));
  }

  @Test
  void savedQualificationEvidenceSatisfiesTheRequiredDocumentRegister() {
    requirement =
        new ApplicationTypeDocumentRequirement(
            applicationType,
            "ACADEMIC_QUALIFICATIONS",
            "Academic qualification evidence",
            true,
            "QUALIFICATIONS",
            2);
    when(requirementRepository
            .findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderBySortOrderAscRequirementCodeAsc(
                applicationType.getId()))
        .thenReturn(List.of(requirement));
    when(applicationRepository.findById(application.getId())).thenReturn(Optional.of(application));
    UUID ordinaryDocumentId = UUID.randomUUID();
    UUID advancedDocumentId = UUID.randomUUID();
    var ordinary = qualificationSitting(QualificationLevel.O_LEVEL, ordinaryDocumentId);
    var advanced = qualificationSitting(QualificationLevel.A_LEVEL, advancedDocumentId);
    when(qualificationSittingRepository
            .findAllByApplicationIdAndDeletedAtIsNullOrderByYearWrittenDesc(application.getId()))
        .thenReturn(List.of(ordinary, advanced));
    when(documentsReportingClient.getUploadedDocuments(
            org.mockito.Mockito.eq("APPLICATION"),
            org.mockito.Mockito.eq(application.getId()),
            org.mockito.Mockito.anyList()))
        .thenReturn(
            List.of(
                qualificationDocument(ordinaryDocumentId, "O_LEVEL", "PENDING"),
                qualificationDocument(advancedDocumentId, "A_LEVEL", "PENDING")));

    var register =
        service.applicantRegister(application.getId(), application.getApplicant().getUserId());
    assertTrue(register.requiredDocumentsUploaded());
    assertFalse(register.requiredDocumentsVerified());
    assertEquals(List.of("ACADEMIC_QUALIFICATIONS"), register.pendingRequirementCodes());
    assertDoesNotThrow(() -> service.assertReadyForSubmission(application));
    assertThrows(IllegalStateException.class, () -> service.assertReadyForReview(application));
  }

  @ParameterizedTest
  @CsvSource({
    "PENDING,PENDING,true,false,PENDING",
    "VERIFIED,VERIFIED,true,true,VERIFIED",
    "VERIFIED,PENDING,true,false,PENDING",
    "VERIFIED,REJECTED,false,false,REJECTED",
    "REJECTED,PENDING,false,false,REJECTED",
    "MISSING,VERIFIED,false,false,MISSING",
    "UNRECOGNISED,PENDING,false,false,MISSING"
  })
  void qualificationReadinessUsesEverySavedCertificate(
      String firstStatus, String secondStatus, boolean uploaded, boolean verified, String state) {
    UUID firstId = UUID.randomUUID();
    UUID secondId = UUID.randomUUID();
    var first = qualificationSitting(QualificationLevel.O_LEVEL, firstId);
    var second = qualificationSitting(QualificationLevel.A_LEVEL, secondId);
    configureQualificationRegister(
        "ACADEMIC_QUALIFICATION_EVIDENCE",
        List.of(first, second),
        List.of(
            qualificationDocument(firstId, "ACADEMIC_QUALIFICATIONS", firstStatus),
            qualificationDocument(secondId, "ACADEMIC_QUALIFICATION_EVIDENCE", secondStatus)));
    var register =
        service.applicantRegister(application.getId(), application.getApplicant().getUserId());
    assertEquals(uploaded, register.requiredDocumentsUploaded());
    assertEquals(verified, register.requiredDocumentsVerified());
    assertEquals(state, register.requirements().getFirst().state());
    var evidence = register.requirements().getFirst().evidenceDocuments();
    assertEquals(2, evidence.size());
    assertEquals(firstId, evidence.getFirst().documentId());
    assertEquals("ACADEMIC_QUALIFICATIONS.png", evidence.getFirst().fileName());
    assertEquals(3, evidence.getLast().documentVersion());
    if ("REJECTED".equals(state)) {
      assertEquals(List.of("ACADEMIC_QUALIFICATION_EVIDENCE"), register.rejectedRequirementCodes());
      assertTrue(
          evidence.stream().anyMatch(item -> "Unreadable evidence".equals(item.rejectionReason())));
    }
    if ("MISSING".equals(state)) {
      assertEquals(List.of("ACADEMIC_QUALIFICATION_EVIDENCE"), register.missingRequirementCodes());
    }
  }

  @ParameterizedTest
  @CsvSource({
    "missing-reference",
    "removed-upload",
    "wrong-type",
    "wrong-owner",
    "wrong-owner-type"
  })
  void unrelatedOrMissingUploadsCannotSatisfyQualificationEvidence(String scenario) {
    UUID documentId = UUID.randomUUID();
    var sitting =
        qualificationSitting(
            QualificationLevel.A_LEVEL, "missing-reference".equals(scenario) ? null : documentId);
    var upload =
        qualificationDocument(
            documentId, "wrong-type".equals(scenario) ? "NATIONAL_ID" : "A_LEVEL", "PENDING");
    if (scenario.startsWith("wrong-owner")) {
      upload =
          new DocumentsReportingClient.UploadedDocumentSnapshot(
              upload.id(),
              "wrong-owner-type".equals(scenario) ? "FINANCE_RECORD" : "APPLICATION",
              "wrong-owner".equals(scenario) ? UUID.randomUUID() : application.getId(),
              upload.documentTypeCode(),
              upload.originalFileName(),
              upload.mimeType(),
              1024,
              "checksum",
              null,
              now,
              "PENDING",
              null,
              null,
              null,
              null,
              null,
              "SUCCEEDED",
              3);
    }
    configureQualificationRegister(
        "ACADEMIC_QUALIFICATIONS",
        List.of(sitting),
        "removed-upload".equals(scenario) ? List.of() : List.of(upload));
    var register =
        service.applicantRegister(application.getId(), application.getApplicant().getUserId());
    assertFalse(register.requiredDocumentsUploaded());
    assertEquals("MISSING", register.requirements().getFirst().state());
    assertEquals(
        null, register.requirements().getFirst().evidenceDocuments().getFirst().documentId());
  }

  @Test
  void levelSpecificRequirementsCannotBeSatisfiedByAnotherQualificationLevel() {
    var ordinary = qualificationSitting(QualificationLevel.O_LEVEL, UUID.randomUUID());
    configureQualificationRegister("A_LEVEL", List.of(ordinary), null);
    assertThrows(IllegalStateException.class, () -> service.assertReadyForSubmission(application));
    verify(documentsReportingClient, org.mockito.Mockito.never())
        .getUploadedDocuments(any(), any(), any());
  }

  @Test
  void specificAwardRequirementsRecogniseTheirAttachedEvidence() {
    UUID documentId = UUID.randomUUID();
    var sitting = qualificationSitting(QualificationLevel.OTHER, documentId);
    sitting.updateAwardDetails(QualificationAwardType.CERTIFICATE, "Certificate in Computing");
    configureQualificationRegister(
        "CERTIFICATE",
        List.of(sitting),
        List.of(qualificationDocument(documentId, "CERTIFICATE", "VERIFIED")));
    recordDocumentProjections();
    service.applicantRegister(application.getId(), application.getApplicant().getUserId());
    assertDoesNotThrow(() -> service.assertReadyForReview(application));
  }

  @Test
  void aLegacyGenericUploadDoesNotHideAnIncompleteNewQualification() {
    UUID documentId = UUID.randomUUID();
    var complete = qualificationSitting(QualificationLevel.O_LEVEL, documentId);
    var incomplete = qualificationSitting(QualificationLevel.A_LEVEL, null);
    configureQualificationRegister(
        "ACADEMIC_QUALIFICATIONS",
        List.of(complete, incomplete),
        List.of(qualificationDocument(documentId, "O_LEVEL", "VERIFIED")));
    var legacy = pendingDocument();
    ReflectionTestUtils.setField(legacy, "requirementCode", "ACADEMIC_QUALIFICATIONS");
    when(documentRepository
            .findAllByApplicationIdAndCurrentTrueAndDeletedAtIsNullOrderByRequirementCodeAsc(
                application.getId()))
        .thenReturn(List.of(legacy));
    assertThrows(IllegalStateException.class, () -> service.assertReadyForSubmission(application));
  }

  @Test
  void legacyGenericEvidenceRemainsValidWithoutAggregateDocumentReferences() {
    var sitting = qualificationSitting(QualificationLevel.A_LEVEL, null);
    configureQualificationRegister("ACADEMIC_QUALIFICATIONS", List.of(sitting), List.of());
    var legacy = pendingDocument();
    ReflectionTestUtils.setField(legacy, "requirementCode", "ACADEMIC_QUALIFICATIONS");
    when(documentRepository
            .findAllByApplicationIdAndCurrentTrueAndDeletedAtIsNullOrderByRequirementCodeAsc(
                application.getId()))
        .thenReturn(List.of(legacy));
    assertDoesNotThrow(() -> service.assertReadyForSubmission(application));
  }

  private void configureQualificationRegister(
      String code,
      List<ApplicantQualificationSitting> sittings,
      List<DocumentsReportingClient.UploadedDocumentSnapshot> uploads) {
    requirement =
        new ApplicationTypeDocumentRequirement(
            applicationType, code, "Qualification evidence", true, "QUALIFICATIONS", 2);
    when(requirementRepository
            .findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderBySortOrderAscRequirementCodeAsc(
                applicationType.getId()))
        .thenReturn(List.of(requirement));
    org.mockito.Mockito.lenient()
        .when(applicationRepository.findById(application.getId()))
        .thenReturn(Optional.of(application));
    when(qualificationSittingRepository
            .findAllByApplicationIdAndDeletedAtIsNullOrderByYearWrittenDesc(application.getId()))
        .thenReturn(sittings);
    if (uploads != null && sittings.stream().anyMatch(sitting -> sitting.getDocumentId() != null))
      when(documentsReportingClient.getUploadedDocuments(
              org.mockito.Mockito.eq("APPLICATION"),
              org.mockito.Mockito.eq(application.getId()),
              org.mockito.Mockito.anyList()))
          .thenReturn(uploads);
  }

  @Test
  void backgroundVerificationReadinessDoesNotRequireAnApplicantBearerToken() {
    UUID documentId = UUID.randomUUID();
    configureQualificationRegister(
        "ACADEMIC_QUALIFICATIONS",
        List.of(qualificationSitting(QualificationLevel.A_LEVEL, documentId)),
        null);
    org.mockito.Mockito.lenient()
        .when(
            documentsReportingClient.getUploadedDocuments(
                org.mockito.Mockito.eq("APPLICATION"),
                org.mockito.Mockito.eq(application.getId()),
                org.mockito.Mockito.anyList()))
        .thenThrow(
            new IllegalStateException(
                "There is no user bearer token on the message listener thread"));
    assertFalse(service.isReadyForReview(application));
    verify(documentsReportingClient, org.mockito.Mockito.never())
        .getUploadedDocuments(any(), any(), any());
  }

  @Test
  void qualificationSnapshotsSupportBackgroundReadinessAndSubsequentVerificationEvents() {
    UUID documentId = UUID.randomUUID();
    var sitting = qualificationSitting(QualificationLevel.A_LEVEL, documentId);
    configureQualificationRegister(
        "ACADEMIC_QUALIFICATIONS",
        List.of(sitting),
        List.of(qualificationDocument(documentId, "A_LEVEL", "PENDING")));
    var projections = recordDocumentProjections();
    service.applicantRegister(application.getId(), application.getApplicant().getUserId());
    assertEquals(1, projections.size());
    assertFalse(service.isReadyForReview(application));
    var projection = projections.getFirst();
    service.applyVerification(verificationEvent(projection, "VERIFIED", null, 4));
    assertTrue(service.isReadyForReview(application));
    // A delayed snapshot cannot undo a newer verification decision.
    service.applicantRegister(application.getId(), application.getApplicant().getUserId());
    assertEquals(ApplicationDocument.VerificationStatus.VERIFIED, projection.getStatus());
    assertEquals(4, projection.getLastDocumentVersion());
    assertEquals(1, projections.size());
  }

  @ParameterizedTest
  @CsvSource({"VERIFIED,true", "REJECTED,false"})
  void verificationEventsProjectExistingQualificationEvidenceBeforeAnyWorkspaceReload(
      String status, boolean ready) {
    UUID documentId = UUID.randomUUID();
    var sitting = qualificationSitting(QualificationLevel.A_LEVEL, documentId);
    configureQualificationRegister("ACADEMIC_QUALIFICATIONS", List.of(sitting), null);
    var projections = recordDocumentProjections();
    var event =
        new DocumentVerificationChangedEvent(
            UUID.randomUUID(),
            1,
            now,
            documentId,
            "APPLICATION",
            application.getId(),
            "A_LEVEL",
            status,
            UUID.randomUUID(),
            now,
            null,
            "REJECTED".equals(status) ? "Certificate is unreadable" : null,
            4);
    service.applyVerification(event);
    assertEquals(1, projections.size());
    assertEquals(ready, service.isReadyForReview(application));
    assertEquals(4, projections.getFirst().getLastDocumentVersion());
    service.applyVerification(event);
    assertEquals(1, projections.size());
    verify(documentsReportingClient, org.mockito.Mockito.never())
        .getUploadedDocuments(any(), any(), any());
    if (!ready)
      verify(integrationOutboxService)
          .enqueueMissingDocumentsNotification(
              application,
              "A_LEVEL",
              "Certificate is unreadable",
              documentId,
              4,
              event.verifiedByUserId());
  }

  @ParameterizedTest
  @CsvSource({
    "FINANCE_RECORD,A_LEVEL,false",
    "APPLICATION,NATIONAL_ID,true",
    "APPLICATION,A_LEVEL,false"
  })
  void unrelatedVerificationEventsCannotCreateQualificationProjections(
      String ownerType, String type, boolean matchingDocument) {
    UUID documentId = UUID.randomUUID();
    org.mockito.Mockito.lenient()
        .when(
            qualificationSittingRepository
                .findAllByApplicationIdAndDeletedAtIsNullOrderByYearWrittenDesc(
                    application.getId()))
        .thenReturn(
            List.of(
                qualificationSitting(
                    QualificationLevel.A_LEVEL,
                    matchingDocument ? documentId : UUID.randomUUID())));
    service.applyVerification(
        new DocumentVerificationChangedEvent(
            UUID.randomUUID(),
            1,
            now,
            documentId,
            ownerType,
            application.getId(),
            type,
            "VERIFIED",
            UUID.randomUUID(),
            now,
            null,
            null,
            4));
    verify(documentRepository, org.mockito.Mockito.never()).saveAndFlush(any());
  }

  @Test
  void oneGenericCertificateSharedByTwoSittingsCreatesOnlyOneVerificationProjection() {
    UUID documentId = UUID.randomUUID();
    configureQualificationRegister(
        "ACADEMIC_QUALIFICATIONS",
        List.of(
            qualificationSitting(QualificationLevel.O_LEVEL, documentId),
            qualificationSitting(QualificationLevel.A_LEVEL, documentId)),
        List.of(qualificationDocument(documentId, "ACADEMIC_QUALIFICATIONS", "VERIFIED")));
    var projections = recordDocumentProjections();
    service.applicantRegister(application.getId(), application.getApplicant().getUserId());
    assertEquals(1, projections.size());
    assertTrue(service.isReadyForReview(application));
  }

  @Test
  void verificationOfAReplacedQualificationCertificateDoesNotRequestAnotherReplacement() {
    UUID documentId = UUID.randomUUID();
    configureQualificationRegister(
        "ACADEMIC_QUALIFICATIONS",
        List.of(qualificationSitting(QualificationLevel.A_LEVEL, documentId)),
        List.of(qualificationDocument(documentId, "A_LEVEL", "PENDING")));
    var projections = recordDocumentProjections();
    service.applicantRegister(application.getId(), application.getApplicant().getUserId());
    when(qualificationSittingRepository
            .findAllByApplicationIdAndDeletedAtIsNullOrderByYearWrittenDesc(application.getId()))
        .thenReturn(List.of(qualificationSitting(QualificationLevel.A_LEVEL, UUID.randomUUID())));
    service.applyVerification(
        verificationEvent(projections.getFirst(), "REJECTED", "Old certificate unreadable", 4));
    assertEquals(
        ApplicationDocument.VerificationStatus.PENDING, projections.getFirst().getStatus());
    org.mockito.Mockito.verifyNoInteractions(integrationOutboxService);
  }

  private List<ApplicationDocument> recordDocumentProjections() {
    List<ApplicationDocument> projections = new java.util.ArrayList<>();
    org.mockito.Mockito.lenient()
        .when(
            documentRepository
                .findAllByApplicationIdAndCurrentTrueAndDeletedAtIsNullOrderByRequirementCodeAsc(
                    application.getId()))
        .thenAnswer(invocation -> List.copyOf(projections));
    org.mockito.Mockito.lenient()
        .when(documentRepository.findByDocumentIdAndCurrentTrueAndDeletedAtIsNull(any()))
        .thenAnswer(
            invocation ->
                projections.stream()
                    .filter(document -> document.getDocumentId().equals(invocation.getArgument(0)))
                    .findFirst());
    org.mockito.stubbing.Answer<ApplicationDocument> save =
        invocation -> {
          ApplicationDocument document = invocation.getArgument(0);
          if (!projections.contains(document)) projections.add(document);
          return document;
        };
    org.mockito.Mockito.lenient().when(documentRepository.save(any())).thenAnswer(save);
    org.mockito.Mockito.lenient().when(documentRepository.saveAndFlush(any())).thenAnswer(save);
    return projections;
  }

  private ApplicantQualificationSitting qualificationSitting(
      QualificationLevel level, UUID documentId) {
    var sitting =
        new ApplicantQualificationSitting(
            application, level, null, "School", "100", "200", 2025, null, documentId);
    ReflectionTestUtils.setField(sitting, "id", UUID.randomUUID());
    return sitting;
  }

  private DocumentsReportingClient.UploadedDocumentSnapshot qualificationDocument(
      UUID documentId, String type, String status) {
    return new DocumentsReportingClient.UploadedDocumentSnapshot(
        documentId,
        "APPLICATION",
        application.getId(),
        type,
        type + ".png",
        "image/png",
        1024,
        "a".repeat(64),
        application.getApplicant().getUserId(),
        now,
        status,
        List.of("VERIFIED", "REJECTED").contains(status)
            ? application.getApplicant().getUserId()
            : null,
        List.of("VERIFIED", "REJECTED").contains(status) ? now : null,
        null,
        "REJECTED".equals(status) ? "Unreadable evidence" : null,
        null,
        "SUCCEEDED",
        3);
  }

  @Test
  void academicUnitRegisterAggregatesDocumentStateAcrossApplicationsOwnedByTheUnit() {
    UUID owningAcademicUnitId = UUID.randomUUID();
    ProgrammeSelectionSnapshot snapshot =
        new ProgrammeSelectionSnapshot(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "BSCIT",
            "Bachelor of Science in IT",
            "Bachelor of Science Honours Degree",
            owningAcademicUnitId,
            "Department of Computing",
            "2027.1");
    ApplicationProgrammeChoice choice = new ApplicationProgrammeChoice(application, snapshot, 1);
    when(programmeChoiceRepository.findAllByOwningAcademicUnitId(owningAcademicUnitId))
        .thenReturn(List.of(choice));
    when(applicationRepository.findAllById(List.of(application.getId())))
        .thenReturn(List.of(application));
    when(requirementRepository
            .findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderBySortOrderAscRequirementCodeAsc(
                applicationType.getId()))
        .thenReturn(List.of(requirement));
    when(documentRepository
            .findAllByApplicationIdAndCurrentTrueAndDeletedAtIsNullOrderByRequirementCodeAsc(
                application.getId()))
        .thenReturn(List.of());

    List<AdmissionsDocumentViews.AcademicUnitApplicationDocumentEntry> register =
        service.academicUnitRegister(owningAcademicUnitId);

    org.junit.jupiter.api.Assertions.assertEquals(1, register.size());
    AdmissionsDocumentViews.AcademicUnitApplicationDocumentEntry entry = register.get(0);
    org.junit.jupiter.api.Assertions.assertEquals("EMH-2027-0001", entry.applicationNumber());
    org.junit.jupiter.api.Assertions.assertEquals("Nyasha Moyo", entry.applicantName());
    org.junit.jupiter.api.Assertions.assertEquals(
        List.of("NATIONAL_ID"), entry.documents().missingRequirementCodes());
  }

  @Test
  void submissionRequiresUploadedEvidenceAndReviewRequiresVerification() {
    when(requirementRepository
            .findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderBySortOrderAscRequirementCodeAsc(
                applicationType.getId()))
        .thenReturn(List.of(requirement));
    when(documentRepository
            .findAllByApplicationIdAndCurrentTrueAndDeletedAtIsNullOrderByRequirementCodeAsc(
                application.getId()))
        .thenReturn(List.of());

    assertThrows(IllegalStateException.class, () -> service.assertReadyForSubmission(application));

    ApplicationDocument pending = pendingDocument();
    when(documentRepository
            .findAllByApplicationIdAndCurrentTrueAndDeletedAtIsNullOrderByRequirementCodeAsc(
                application.getId()))
        .thenReturn(List.of(pending));
    assertDoesNotThrow(() -> service.assertReadyForSubmission(application));
    assertThrows(IllegalStateException.class, () -> service.assertReadyForReview(application));
    assertFalse(service.isReadyForReview(application));

    DocumentVerificationChangedEvent verifiedEvent =
        verificationEvent(pending, "VERIFIED", null, 1);
    pending.applyVerification(verifiedEvent);
    assertDoesNotThrow(() -> service.assertReadyForReview(application));
    assertTrue(service.isReadyForReview(application));
  }

  @Test
  void emptyDocumentRequirementConfigurationDoesNotPassSubmissionGate() {
    when(applicationRepository.findById(application.getId())).thenReturn(Optional.of(application));
    when(requirementRepository
            .findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderBySortOrderAscRequirementCodeAsc(
                applicationType.getId()))
        .thenReturn(List.of());

    AdmissionsDocumentViews.ApplicationDocumentRegister register =
        service.applicantRegister(application.getId(), application.getApplicant().getUserId());

    assertFalse(register.requiredDocumentsUploaded());
    assertFalse(register.requiredDocumentsVerified());
    assertThrows(IllegalStateException.class, () -> service.assertReadyForSubmission(application));
  }

  @Test
  void rejectedVerificationUpdatesProjectionAndQueuesMissingDocumentNotification() {
    ApplicationDocument pending = pendingDocument();
    DocumentVerificationChangedEvent rejectedEvent =
        verificationEvent(pending, "REJECTED", "The identity number is unreadable.", 1);
    when(documentRepository.findByDocumentIdAndCurrentTrueAndDeletedAtIsNull(
            pending.getDocumentId()))
        .thenReturn(Optional.of(pending));
    when(documentRepository.saveAndFlush(any(ApplicationDocument.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    service.applyVerification(rejectedEvent);

    verify(integrationOutboxService)
        .enqueueMissingDocumentsNotification(
            application,
            "NATIONAL_ID",
            "The identity number is unreadable.",
            pending.getDocumentId(),
            1,
            rejectedEvent.verifiedByUserId());
  }

  @Test
  void ignoresDuplicateOrOlderDocumentVerificationEvents() {
    ApplicationDocument pending = pendingDocument();
    DocumentVerificationChangedEvent verifiedEvent =
        verificationEvent(pending, "VERIFIED", null, 2);
    pending.applyVerification(verifiedEvent);
    when(documentRepository.findByDocumentIdAndCurrentTrueAndDeletedAtIsNull(
            pending.getDocumentId()))
        .thenReturn(Optional.of(pending));

    service.applyVerification(
        verificationEvent(pending, "REJECTED", "Stale rejection evidence.", 1));

    org.mockito.Mockito.verify(documentRepository, org.mockito.Mockito.never()).saveAndFlush(any());
  }

  @Test
  void documentReplacementCannotBypassTheIntakeDeadline() {
    UUID applicantUserId = UUID.randomUUID();
    Applicant applicant =
        new Applicant(
            applicantUserId, "APP-0002", "LOCAL", "Tariro", "Dube", "tariro@example.test");
    AdmissionCycle closedCycle =
        new AdmissionCycle(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "2026-AUG",
            "August 2026",
            now.minusSeconds(172800),
            now.minusSeconds(86400));
    Application closedApplication =
        new Application(closedCycle, applicant, applicationType, "EMH-2026-0099", false);
    ReflectionTestUtils.setField(closedApplication, "id", UUID.randomUUID());
    when(applicationRepository.findById(closedApplication.getId()))
        .thenReturn(Optional.of(closedApplication));

    assertThrows(
        IllegalStateException.class,
        () ->
            service.linkApplicantDocument(
                closedApplication.getId(), applicantUserId, UUID.randomUUID(), "NATIONAL_ID"));

    org.mockito.Mockito.verify(documentsReportingClient, org.mockito.Mockito.never())
        .getUploadedDocument(any());
  }

  @Test
  void draftApplicantCanReplacePendingIdentityEvidenceButSubmittedEvidenceRemainsProtected() {
    ApplicationDocument pending = pendingDocument();

    assertDoesNotThrow(() -> pending.supersede(true));
    assertFalse(pending.isCurrent());

    ApplicationDocument submittedPending = pendingDocument();
    assertThrows(IllegalStateException.class, () -> submittedPending.supersede(false));
    assertTrue(submittedPending.isCurrent());
  }

  private ApplicationDocument pendingDocument() {
    ApplicationDocument document =
        new ApplicationDocument(
            application,
            UUID.randomUUID(),
            "NATIONAL_ID",
            true,
            "identity.pdf",
            "application/pdf",
            "a".repeat(64),
            now,
            null);
    ReflectionTestUtils.setField(document, "id", UUID.randomUUID());
    return document;
  }

  private DocumentVerificationChangedEvent verificationEvent(
      ApplicationDocument document, String status, String rejectionReason, long version) {
    return new DocumentVerificationChangedEvent(
        UUID.randomUUID(),
        DocumentVerificationChangedEvent.CURRENT_SCHEMA_VERSION,
        now,
        document.getDocumentId(),
        "APPLICATION",
        application.getId(),
        document.getRequirementCode().startsWith("QUALIFICATION_")
            ? "ACADEMIC_QUALIFICATIONS"
            : "NATIONAL_ID",
        status,
        UUID.randomUUID(),
        now,
        status.equals("VERIFIED") ? "Identity confirmed." : null,
        rejectionReason,
        version);
  }
}
