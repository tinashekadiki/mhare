package zw.ac.uz.emhare.admissions.application;

import jakarta.transaction.Transactional;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import zw.ac.uz.emhare.admissions.application.AdmissionsDocumentViews.AcademicUnitApplicationDocumentEntry;
import zw.ac.uz.emhare.admissions.application.AdmissionsDocumentViews.ApplicationDocumentEvidence;
import zw.ac.uz.emhare.admissions.application.AdmissionsDocumentViews.ApplicationDocumentRegister;
import zw.ac.uz.emhare.admissions.application.AdmissionsDocumentViews.ApplicationDocumentRequirementState;
import zw.ac.uz.emhare.admissions.application.AdmissionsDocumentViews.DocumentRequirementSummary;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantQualificationSitting;
import zw.ac.uz.emhare.admissions.domain.model.Application;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationDocument;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationDocumentRequirementSnapshot;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationStatus;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeDocumentRequirement;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeDocumentRequirementCategory;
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
import zw.ac.uz.emhare.admissions.integration.DocumentsReportingClient.UploadedDocumentSnapshot;
import zw.ac.uz.emhare.common.messaging.DocumentVerificationChangedEvent;

/**
 * @author Tinashe K
 */
@Service
public class AdmissionsDocumentService {
  private final ApplicationRepository applicationRepository;
  private final ApplicationTypeRepository applicationTypeRepository;
  private final ApplicationTypeDocumentRequirementRepository requirementRepository;
  private final ApplicationDocumentRequirementSnapshotRepository requirementSnapshotRepository;
  private final ApplicationTypeDocumentRequirementCategoryRepository requirementCategoryRepository;
  private final zw.ac.uz.emhare.admissions.infrastructure.persistence
          .ApplicantEmploymentHistoryRepository
      employmentRepository;
  private final ApplicationDocumentRepository documentRepository;
  private final ApplicantQualificationSittingRepository qualificationSittingRepository;
  private final zw.ac.uz.emhare.admissions.infrastructure.persistence
          .ApplicantIdentityNameCorrectionRepository
      identityNameCorrectionRepository;
  private final ApplicationProgrammeChoiceRepository programmeChoiceRepository;
  private final DocumentsReportingClient documentsReportingClient;
  private final AdmissionsIntegrationOutboxService integrationOutboxService;
  private final Clock clock;

  public AdmissionsDocumentService(
      ApplicationRepository applicationRepository,
      ApplicationTypeRepository applicationTypeRepository,
      ApplicationTypeDocumentRequirementRepository requirementRepository,
      ApplicationDocumentRequirementSnapshotRepository requirementSnapshotRepository,
      ApplicationTypeDocumentRequirementCategoryRepository requirementCategoryRepository,
      ApplicationDocumentRepository documentRepository,
      zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicantEmploymentHistoryRepository
          employmentRepository,
      ApplicantQualificationSittingRepository qualificationSittingRepository,
      zw.ac.uz.emhare.admissions.infrastructure.persistence
              .ApplicantIdentityNameCorrectionRepository
          identityNameCorrectionRepository,
      ApplicationProgrammeChoiceRepository programmeChoiceRepository,
      DocumentsReportingClient documentsReportingClient,
      AdmissionsIntegrationOutboxService integrationOutboxService,
      Clock clock) {
    this.applicationRepository = applicationRepository;
    this.applicationTypeRepository = applicationTypeRepository;
    this.requirementRepository = requirementRepository;
    this.requirementSnapshotRepository = requirementSnapshotRepository;
    this.requirementCategoryRepository = requirementCategoryRepository;
    this.documentRepository = documentRepository;
    this.employmentRepository = employmentRepository;
    this.qualificationSittingRepository = qualificationSittingRepository;
    this.identityNameCorrectionRepository = identityNameCorrectionRepository;
    this.programmeChoiceRepository = programmeChoiceRepository;
    this.documentsReportingClient = documentsReportingClient;
    this.integrationOutboxService = integrationOutboxService;
    this.clock = clock;
  }

  @Transactional
  public boolean isCurrentResearchEvidence(UUID applicationId, UUID documentId) {
    return documentRepository.isCurrentResearchEvidence(applicationId, documentId);
  }

  @Transactional
  public DocumentRequirementSummary createRequirement(
      UUID applicationTypeId,
      String requirementCode,
      String requirementName,
      boolean required,
      int sortOrder) {
    ApplicationType applicationType =
        applicationTypeRepository
            .findById(applicationTypeId)
            .orElseThrow(() -> new IllegalArgumentException("Application type was not found."));
    applicationType.requireCurrent();
    String normalizedCode = normalizeCode(requirementCode);
    if (requirementRepository
        .findByApplicationTypeIdAndRequirementCodeAndActiveTrueAndDeletedAtIsNull(
            applicationTypeId, normalizedCode)
        .isPresent()) {
      throw new IllegalStateException(
          "This application type already has the document requirement.");
    }
    return requirementSummary(
        requirementRepository.saveAndFlush(
            new ApplicationTypeDocumentRequirement(
                applicationType, normalizedCode, requirementName, required, sortOrder)));
  }

  @Transactional
  public List<DocumentRequirementSummary> requirements(UUID applicationTypeId) {
    return requirementRepository
        .findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderBySortOrderAscRequirementCodeAsc(
            applicationTypeId)
        .stream()
        .map(this::requirementSummary)
        .toList();
  }

  @Transactional
  public void snapshotRequirements(Application application) {
    if (!requirementSnapshotRepository
        .findAllByApplicationIdAndDeletedAtIsNullOrderBySortOrderAscRequirementCodeAsc(
            application.getId())
        .isEmpty()) {
      return;
    }
    List<ApplicationDocumentRequirementSnapshot> snapshots =
        requirementRepository
            .findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderBySortOrderAscRequirementCodeAsc(
                application.getApplicationType().getId())
            .stream()
            .map(
                requirement -> {
                  List<String> categoryCodes =
                      requirementCategoryRepository
                          .findAllByDocumentRequirementIdAndDeletedAtIsNull(requirement.getId())
                          .stream()
                          .map(ApplicationTypeDocumentRequirementCategory::getApplicantCategoryCode)
                          .toList();
                  return new java.util.AbstractMap.SimpleImmutableEntry<>(
                      requirement, categoryCodes);
                })
            .filter(
                entry ->
                    entry.getValue().isEmpty()
                        || entry
                            .getValue()
                            .contains(application.getApplicant().getApplicantCategoryCode()))
            .map(
                entry ->
                    new ApplicationDocumentRequirementSnapshot(
                        application, entry.getKey(), entry.getValue()))
            .toList();
    if (!snapshots.isEmpty()) requirementSnapshotRepository.saveAllAndFlush(snapshots);
  }

  @Transactional
  public ApplicationDocumentRegister linkApplicantDocument(
      UUID applicationId, UUID applicantUserId, UUID documentId, String requirementCode) {
    Application application = requireApplicantOwnedApplication(applicationId, applicantUserId);
    assertDocumentIntakeOpen(application);
    String normalizedCode = normalizeCode(requirementCode);
    DocumentRule requirement = documentRule(application, normalizedCode);
    ApplicationDocument current =
        documentRepository
            .findByApplicationIdAndRequirementCodeAndCurrentTrueAndDeletedAtIsNull(
                applicationId, normalizedCode)
            .orElse(null);
    if (current != null && current.getDocumentId().equals(documentId)) {
      return register(application);
    }
    UploadedDocumentSnapshot document = documentsReportingClient.getUploadedDocument(documentId);
    validateUploadedDocument(application, requirement, document);
    if (current == null && document.replacesDocumentId() != null) {
      throw new IllegalArgumentException(
          "Replacement document has no current application document.");
    }
    if (current != null) {
      if (!current.getDocumentId().equals(document.replacesDocumentId())) {
        throw new IllegalArgumentException(
            "Replacement must identify the current document. Refresh the application and try"
                + " again.");
      }
      current.supersede(application.getStatus() == ApplicationStatus.DRAFT);
      // Release the unique current-requirement slot before Hibernate inserts its replacement.
      documentRepository.saveAndFlush(current);
      identityNameCorrectionRepository
          .findByApplicationIdAndDocumentIdAndDeletedAtIsNull(
              applicationId, current.getDocumentId())
          .ifPresent(
              correction -> {
                correction.supersede();
                identityNameCorrectionRepository.save(correction);
              });
    }

    ApplicationDocument linked =
        new ApplicationDocument(
            application,
            document.id(),
            requirement.code(),
            requirement.required(),
            document.originalFileName(),
            document.mimeType(),
            document.checksumSha256(),
            clock.instant(),
            current == null ? null : current.getId());
    documentRepository.saveAndFlush(linked);
    return register(application);
  }

  @Transactional
  public ApplicationDocumentRegister applicantRegister(UUID applicationId, UUID applicantUserId) {
    return register(requireApplicantOwnedApplication(applicationId, applicantUserId));
  }

  @Transactional
  public ApplicationDocumentRegister staffRegister(UUID applicationId) {
    return register(requireApplication(applicationId));
  }

  public List<AcademicUnitApplicationDocumentEntry> academicUnitRegister(
      UUID owningAcademicUnitId) {
    List<UUID> applicationIds =
        programmeChoiceRepository.findAllByOwningAcademicUnitId(owningAcademicUnitId).stream()
            .map(choice -> choice.getApplication().getId())
            .distinct()
            .toList();
    List<Application> applications = applicationRepository.findAllById(applicationIds);
    return applications.stream()
        .filter(application -> !application.isDeleted())
        .map(
            application ->
                new AcademicUnitApplicationDocumentEntry(
                    application.getId(),
                    application.getApplicationNumber(),
                    application.getApplicant().getFirstName()
                        + " "
                        + application.getApplicant().getLastName(),
                    application.getStatusCode(),
                    register(application)))
        .toList();
  }

  @Transactional
  public void assertReadyForSubmission(Application application) {
    ApplicationDocumentRegister register = register(application);
    if (!register.requiredDocumentsUploaded()) {
      throw new IllegalStateException(
          "All required documents must be uploaded before final submission.");
    }
  }

  @Transactional
  public void assertReadyForReview(Application application) {
    if (!isReadyForReview(application)) {
      throw new IllegalStateException(
          "All required documents must be verified before application review begins.");
    }
  }

  public boolean isReadyForReview(Application application) {
    return register(application, false).requiredDocumentsVerified();
  }

  @Transactional
  public void applyVerification(DocumentVerificationChangedEvent event) {
    ApplicationDocument document =
        documentRepository
            .findByDocumentIdAndCurrentTrueAndDeletedAtIsNull(event.documentId())
            .orElse(null);
    if (document == null || document.getRequirementCode().startsWith("QUALIFICATION_")) {
      if (!"APPLICATION".equals(event.ownerType())) return;
      var sitting =
          qualificationSittingRepository
              .findAllByApplicationIdAndDeletedAtIsNullOrderByYearWrittenDesc(event.ownerId())
              .stream()
              .filter(value -> event.documentId().equals(value.getDocumentId()))
              .filter(
                  value ->
                      isGeneralQualificationCode(event.documentTypeCode())
                          || matchesQualificationType(event.documentTypeCode(), value))
              .findFirst()
              .orElse(null);
      if (sitting == null) return;
      if (document == null)
        document =
            new ApplicationDocument(
                sitting.getApplication(),
                event.documentId(),
                "QUALIFICATION_" + event.documentId(),
                true,
                null,
                null,
                null,
                event.verifiedAt(),
                null);
    }
    if (!document.applyVerification(event)) return;
    documentRepository.saveAndFlush(document);
    if (document.getStatus() == ApplicationDocument.VerificationStatus.REJECTED) {
      integrationOutboxService.enqueueMissingDocumentsNotification(
          document.getApplication(),
          document.getRequirementCode().startsWith("QUALIFICATION_")
              ? event.documentTypeCode()
              : document.getRequirementCode(),
          document.getRejectionReason(),
          document.getDocumentId(),
          event.documentVersion(),
          event.verifiedByUserId());
    }
  }

  private void validateUploadedDocument(
      Application application, DocumentRule requirement, UploadedDocumentSnapshot document) {
    if (!"APPLICATION".equals(document.ownerType())
        || !application.getId().equals(document.ownerId())) {
      throw new IllegalArgumentException("Uploaded document must be owned by this application.");
    }
    if (!requirement.code().equals(document.documentTypeCode())) {
      throw new IllegalArgumentException(
          "Uploaded document type does not match the selected requirement.");
    }
    if (!"PENDING".equals(document.verificationStatus())) {
      throw new IllegalStateException("Only a newly uploaded pending document can be linked.");
    }
  }

  ApplicationDocumentRegister storedRegister(Application application) {
    return register(application, false);
  }

  private ApplicationDocumentRegister register(Application application) {
    return register(application, true);
  }

  private ApplicationDocumentRegister register(Application application, boolean refreshEvidence) {
    List<DocumentRule> requirements = documentRules(application);
    Map<String, ApplicationDocument> currentDocuments = new LinkedHashMap<>();
    documentRepository
        .findAllByApplicationIdAndCurrentTrueAndDeletedAtIsNullOrderByRequirementCodeAsc(
            application.getId())
        .forEach(document -> currentDocuments.put(document.getRequirementCode(), document));
    List<ApplicantQualificationSitting> sittings =
        qualificationSittingRepository
            .findAllByApplicationIdAndDeletedAtIsNullOrderByYearWrittenDesc(application.getId());
    boolean hasQualificationEvidence =
        requirements.stream()
            .anyMatch(
                requirement ->
                    sittings.stream()
                        .anyMatch(
                            sitting ->
                                sitting.getDocumentId() != null
                                    && matchesQualificationRequirement(requirement, sitting)));
    Map<UUID, UploadedDocumentSnapshot> uploads =
        hasQualificationEvidence && refreshEvidence
            ? documentsReportingClient
                .getUploadedDocuments(
                    "APPLICATION",
                    application.getId(),
                    sittings.stream()
                        .map(ApplicantQualificationSitting::getDocumentId)
                        .filter(java.util.Objects::nonNull)
                        .distinct()
                        .toList())
                .stream()
                .filter(
                    document ->
                        "APPLICATION".equals(document.ownerType())
                            && application.getId().equals(document.ownerId()))
                .collect(Collectors.toMap(UploadedDocumentSnapshot::id, document -> document))
            : Map.of();
    List<String> missing = new ArrayList<>();
    List<String> pending = new ArrayList<>();
    List<String> rejected = new ArrayList<>();
    List<ApplicationDocumentRequirementState> states = new ArrayList<>();
    for (DocumentRule requirement : requirements) {
      ApplicationDocument document = currentDocuments.get(requirement.code());
      String state = document == null ? "MISSING" : document.getStatus().name();
      boolean legacyEvidenceOnly =
          document != null
              && sittings.stream().allMatch(sitting -> sitting.getDocumentId() == null);
      List<ApplicationDocumentEvidence> evidence =
          legacyEvidenceOnly
              ? List.of()
              : sittings.stream()
                  .filter(sitting -> matchesQualificationRequirement(requirement, sitting))
                  .map(
                      sitting ->
                          refreshEvidence
                              ? qualificationEvidence(
                                  sitting,
                                  sitting.getDocumentId() == null
                                      ? null
                                      : uploads.get(sitting.getDocumentId()))
                              : projectedQualificationEvidence(sitting, currentDocuments))
                  .toList();
      if (refreshEvidence) {
        evidence.forEach(
            item -> synchronizeQualificationEvidence(application, currentDocuments, item));
      }
      if (!evidence.isEmpty()) {
        state =
            List.of("MISSING", "REJECTED", "PENDING", "VERIFIED").stream()
                .filter(
                    candidate -> evidence.stream().anyMatch(item -> candidate.equals(item.state())))
                .findFirst()
                .orElseThrow();
      }
      if (requirement.required()) {
        if ("MISSING".equals(state)) missing.add(requirement.code());
        else if ("PENDING".equals(state)) pending.add(requirement.code());
        else if ("REJECTED".equals(state)) rejected.add(requirement.code());
      }
      states.add(
          new ApplicationDocumentRequirementState(
              requirement.code(),
              requirement.name(),
              requirement.required(),
              requirement.captureSectionCode(),
              requirement.applicantCategoryCodes(),
              state,
              document == null ? null : document.getId(),
              document == null ? null : document.getDocumentId(),
              document == null ? null : document.getDocumentFileName(),
              document == null ? null : document.getDocumentMimeType(),
              document == null ? null : document.getDocumentChecksumSha256(),
              document == null ? null : document.getLinkedAt(),
              document == null ? null : document.getVerifiedByUserId(),
              document == null ? null : document.getVerifiedAt(),
              document == null ? null : document.getRejectionReason(),
              document == null ? 0 : document.getLastDocumentVersion(),
              document == null ? 0 : document.getVersion(),
              evidence));
    }
    boolean hasRequirements =
        requirements.stream().anyMatch(rule -> !rule.code().startsWith("EMPLOYMENT_RECORD_"));
    return new ApplicationDocumentRegister(
        application.getId(),
        application.getApplicationNumber(),
        hasRequirements && missing.isEmpty() && rejected.isEmpty(),
        hasRequirements && missing.isEmpty() && pending.isEmpty() && rejected.isEmpty(),
        List.copyOf(missing),
        List.copyOf(pending),
        List.copyOf(rejected),
        List.copyOf(states));
  }

  private void synchronizeQualificationEvidence(
      Application application,
      Map<String, ApplicationDocument> currentDocuments,
      ApplicationDocumentEvidence evidence) {
    if ("MISSING".equals(evidence.state())) return;
    ApplicationDocument projection =
        currentDocuments.values().stream()
            .filter(value -> value.getDocumentId().equals(evidence.documentId()))
            .findFirst()
            .orElse(null);
    if (projection == null) {
      projection =
          new ApplicationDocument(
              application,
              evidence.documentId(),
              "QUALIFICATION_" + evidence.documentId(),
              true,
              evidence.fileName(),
              evidence.mimeType(),
              evidence.checksumSha256(),
              evidence.linkedAt(),
              null);
      currentDocuments.put(projection.getRequirementCode(), projection);
    }
    projection.refreshEvidenceSnapshot(
        evidence.fileName(),
        evidence.mimeType(),
        evidence.checksumSha256(),
        ApplicationDocument.VerificationStatus.valueOf(evidence.state()),
        evidence.verifiedByUserId(),
        evidence.verifiedAt(),
        evidence.rejectionReason(),
        evidence.documentVersion());
    documentRepository.save(projection);
  }

  private ApplicationDocumentEvidence projectedQualificationEvidence(
      ApplicantQualificationSitting sitting, Map<String, ApplicationDocument> currentDocuments) {
    ApplicationDocument document =
        currentDocuments.values().stream()
            .filter(value -> value.getDocumentId().equals(sitting.getDocumentId()))
            .findFirst()
            .orElse(null);
    return new ApplicationDocumentEvidence(
        qualificationEvidenceLabel(sitting),
        document == null ? "MISSING" : document.getStatus().name(),
        sitting.getId(),
        document == null ? null : document.getDocumentId(),
        document == null ? null : document.getDocumentFileName(),
        document == null ? null : document.getDocumentMimeType(),
        document == null ? null : document.getDocumentChecksumSha256(),
        document == null ? null : document.getLinkedAt(),
        document == null ? null : document.getVerifiedByUserId(),
        document == null ? null : document.getVerifiedAt(),
        document == null ? null : document.getRejectionReason(),
        document == null ? 0 : document.getLastDocumentVersion(),
        sitting.getVersion());
  }

  private String qualificationEvidenceLabel(ApplicantQualificationSitting sitting) {
    return sitting.getLevel().name().replace('_', ' ') + " · " + sitting.getYearWritten();
  }

  private boolean matchesQualificationRequirement(
      DocumentRule requirement, ApplicantQualificationSitting sitting) {
    return isGeneralQualificationCode(requirement.code())
        || ("QUALIFICATIONS".equals(requirement.captureSectionCode())
            && matchesQualificationType(requirement.code(), sitting));
  }

  private boolean isGeneralQualificationCode(String code) {
    return "ACADEMIC_QUALIFICATIONS".equals(code) || "ACADEMIC_QUALIFICATION_EVIDENCE".equals(code);
  }

  private boolean matchesQualificationType(String code, ApplicantQualificationSitting sitting) {
    return sitting.getLevel().name().equals(code)
        || (sitting.getAwardType() != null && sitting.getAwardType().name().equals(code));
  }

  private ApplicationDocumentEvidence qualificationEvidence(
      ApplicantQualificationSitting sitting, UploadedDocumentSnapshot upload) {
    if (upload != null
        && !isGeneralQualificationCode(upload.documentTypeCode())
        && !matchesQualificationType(upload.documentTypeCode(), sitting)) {
      upload = null;
    }
    String state =
        upload == null
            ? "MISSING"
            : switch (upload.verificationStatus()) {
              case "PENDING", "VERIFIED", "REJECTED" -> upload.verificationStatus();
              case null, default -> "MISSING";
            };
    return new ApplicationDocumentEvidence(
        qualificationEvidenceLabel(sitting),
        state,
        sitting.getId(),
        upload == null ? null : upload.id(),
        upload == null ? null : upload.originalFileName(),
        upload == null ? null : upload.mimeType(),
        upload == null ? null : upload.checksumSha256(),
        upload == null ? null : upload.uploadedAt(),
        upload == null ? null : upload.verifiedByUserId(),
        upload == null ? null : upload.verifiedAt(),
        upload == null ? null : upload.rejectionReason(),
        upload == null ? 0 : upload.version(),
        sitting.getVersion());
  }

  private DocumentRule documentRule(Application application, String requirementCode) {
    return documentRules(application).stream()
        .filter(requirement -> requirement.code().equals(requirementCode))
        .findFirst()
        .orElseThrow(
            () ->
                new IllegalArgumentException(
                    "Document requirement is not part of this application's snapshot."));
  }

  private List<DocumentRule> documentRules(Application application) {
    var rules = new ArrayList<>(configuredDocumentRules(application));
    for (var employment :
        employmentRepository.findAllByApplicantIdAndDeletedAtIsNullOrderByStartedOnDesc(
            application.getApplicant().getId())) {
      rules.add(
          new DocumentRule(
              "EMPLOYMENT_RECORD_" + employment.getId().toString().toUpperCase(Locale.ROOT),
              employment.getEmployerName() + " · " + employment.getPositionTitle(),
              false,
              "EMPLOYMENT_HISTORY",
              List.of()));
    }
    return rules;
  }

  private List<DocumentRule> configuredDocumentRules(Application application) {
    List<ApplicationDocumentRequirementSnapshot> snapshots =
        requirementSnapshotRepository
            .findAllByApplicationIdAndDeletedAtIsNullOrderBySortOrderAscRequirementCodeAsc(
                application.getId());
    if (!snapshots.isEmpty()) {
      return snapshots.stream()
          .map(
              snapshot ->
                  new DocumentRule(
                      snapshot.getRequirementCode(),
                      snapshot.getRequirementName(),
                      snapshot.isRequired(),
                      snapshot.getCaptureSectionCode(),
                      snapshot.getApplicantCategoryCodes()))
          .toList();
    }
    return requirementRepository
        .findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderBySortOrderAscRequirementCodeAsc(
            application.getApplicationType().getId())
        .stream()
        .map(
            requirement ->
                new DocumentRule(
                    requirement.getRequirementCode(),
                    requirement.getRequirementName(),
                    requirement.isRequired(),
                    requirement.getCaptureSectionCode(),
                    List.of()))
        .toList();
  }

  private record DocumentRule(
      String code,
      String name,
      boolean required,
      String captureSectionCode,
      List<String> applicantCategoryCodes) {}

  private Application requireApplicantOwnedApplication(UUID applicationId, UUID applicantUserId) {
    Application application = requireApplication(applicationId);
    if (!application.getApplicant().getUserId().equals(applicantUserId)) {
      throw new IllegalArgumentException("Application was not found.");
    }
    return application;
  }

  private void assertDocumentIntakeOpen(Application application) {
    if (application.getStatus() != ApplicationStatus.DRAFT
        && application.getStatus() != ApplicationStatus.SUBMITTED) {
      throw new IllegalStateException(
          "Documents can only be uploaded while the application is in draft or awaiting review.");
    }
    if (java.time.LocalDate.now(clock).isAfter(application.getIntakeEndsOn())) {
      throw new IllegalStateException(
          "The application document deadline has passed. Contact Admissions for an authorised"
              + " exception.");
    }
  }

  private Application requireApplication(UUID applicationId) {
    return applicationRepository
        .findById(applicationId)
        .orElseThrow(() -> new IllegalArgumentException("Application was not found."));
  }

  private String normalizeCode(String value) {
    if (value == null || value.isBlank())
      throw new IllegalArgumentException("Requirement code is required.");
    return value.trim().toUpperCase(Locale.ROOT);
  }

  private DocumentRequirementSummary requirementSummary(
      ApplicationTypeDocumentRequirement requirement) {
    return new DocumentRequirementSummary(
        requirement.getId(),
        requirement.getApplicationType().getId(),
        requirement.getRequirementCode(),
        requirement.getRequirementName(),
        requirement.isRequired(),
        requirement.getCaptureSectionCode(),
        requirementCategoryRepository
            .findAllByDocumentRequirementIdAndDeletedAtIsNull(requirement.getId())
            .stream()
            .map(ApplicationTypeDocumentRequirementCategory::getApplicantCategoryCode)
            .toList(),
        requirement.getSortOrder(),
        requirement.isActive(),
        requirement.getVersion());
  }
}
