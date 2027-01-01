package zw.ac.uz.emhare.admissions.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import zw.ac.uz.emhare.admissions.application.AdmissionsDocumentViews.ApplicationDocumentRegister;
import zw.ac.uz.emhare.admissions.application.ApplicantViews.ApplicantProfile;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantEmploymentHistory;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantNextOfKin;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantReferee;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantRefereeInvitation;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationProfessionalAchievement;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationRefereeNomination;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationSection;
import zw.ac.uz.emhare.admissions.domain.model.QualificationAwardType;
import zw.ac.uz.emhare.admissions.domain.model.QualificationLevel;

/** Applicant workspace and staff-verification API contracts. @author Tinashe K */
public final class ApplicantApplicationWorkspaceViews {
  private ApplicantApplicationWorkspaceViews() {}

  public record ApplicationWorkspace(
      ApplicationSummary application,
      ApplicantProfile profile,
      List<ApplicationSectionSummary> sections,
      List<NextOfKinSummary> nextOfKin,
      List<SchoolAttendanceSummary> schoolsAttended,
      List<EmploymentHistorySummary> employmentHistory,
      List<RefereeSummary> referees,
      PriorUzDeclarationSummary priorUzDeclaration,
      boolean professionalAchievementsDeclaredNone,
      List<ProfessionalAchievementSummary> professionalAchievements,
      List<ProgrammeEntryPreferenceSummary> programmeEntryPreferences,
      List<QualificationSittingSummary> qualifications,
      ApplicationDocumentRegister documents,
      IdentityNameCorrectionSummary identityNameCorrection,
      boolean readyForSubmission,
      List<String> missingRequirements,
      Instant declarationAcceptedAt,
      String declarationVersion,
      AdmissionsApplicationWorkflowProgress workflowProgress) {
    public List<QualificationTypeOption> getQualificationTypes() {
      return Stream.concat(
              Stream.of(QualificationLevel.O_LEVEL, QualificationLevel.A_LEVEL)
                  .map(
                      level ->
                          new QualificationTypeOption(
                              level.name(),
                              level == QualificationLevel.O_LEVEL ? "O Level" : "A Level",
                              level,
                              null)),
              Arrays.stream(QualificationAwardType.values())
                  .map(
                      award -> {
                        QualificationLevel level =
                            switch (award) {
                              case MASTERS, DEGREE -> QualificationLevel.DEGREE;
                              case CERTIFICATE, OTHER -> QualificationLevel.OTHER;
                              case DIPLOMA -> QualificationLevel.DIPLOMA;
                              case PROFESSIONAL -> QualificationLevel.PROFESSIONAL;
                            };
                        return new QualificationTypeOption(
                            award.name(),
                            award == QualificationAwardType.PROFESSIONAL
                                ? "Professional qualification"
                                : label(award),
                            level,
                            award);
                      }))
          .toList();
    }

    public List<AchievementTypeOption> getAchievementTypes() {
      return Arrays.stream(ApplicationProfessionalAchievement.Type.values())
          .map(type -> new AchievementTypeOption(type.name(), label(type)))
          .toList();
    }

    private static String label(Enum<?> type) {
      return type.name().charAt(0)
          + type.name().substring(1).toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
    }
  }

  public record QualificationTypeOption(
      String value, String label, QualificationLevel level, QualificationAwardType awardTypeCode) {}

  public record AchievementTypeOption(String value, String label) {}

  public record PriorUzDeclarationSummary(
      boolean previouslyStudiedAtUz,
      String registrationNumber,
      LocalDate enrolmentStartedOn,
      LocalDate enrolmentEndedOn,
      Boolean previouslyAcceptedOffer,
      Boolean previouslyTookUpPlace,
      long version) {}

  public record ProfessionalAchievementSummary(
      UUID id,
      String type,
      String title,
      String organisation,
      LocalDate achievedOn,
      String description,
      long version) {}

  public record ProgrammeEntryPreferenceSummary(
      UUID programmeChoiceId,
      UUID entryOptionId,
      String entryOptionCode,
      String entryOptionName,
      int preferenceRank) {}

  public record ApplicationSectionSummary(
      UUID id,
      String code,
      String name,
      boolean required,
      boolean repeatable,
      int minimumRecords,
      int sortOrder,
      String status,
      Instant completedAt,
      String completionSummary,
      long version) {
    static ApplicationSectionSummary from(ApplicationSection section) {
      return new ApplicationSectionSummary(
          section.getId(),
          section.getSectionCode(),
          section.getSectionName(),
          section.isRequired(),
          section.isRepeatable(),
          section.getMinimumRecords(),
          section.getSortOrder(),
          section.getStatus().name(),
          section.getCompletedAt(),
          section.getCompletionSummary(),
          section.getVersion());
    }
  }

  public record NextOfKinSummary(
      UUID id,
      String fullName,
      String relationshipCode,
      String phoneNumber,
      String email,
      String address,
      boolean primary,
      long version) {
    static NextOfKinSummary from(ApplicantNextOfKin value) {
      return new NextOfKinSummary(
          value.getId(),
          value.getFullName(),
          value.getRelationshipCode(),
          value.getPhoneNumber(),
          value.getEmail(),
          value.getAddress(),
          value.isPrimary(),
          value.getVersion());
    }
  }

  public record SchoolAttendanceSummary(
      UUID id,
      String schoolName,
      String countryCode,
      LocalDate startedOn,
      LocalDate endedOn,
      long version) {
    public static SchoolAttendanceSummary from(
        zw.ac.uz.emhare.admissions.domain.model.ApplicantSchoolAttendance school) {
      return new SchoolAttendanceSummary(
          school.getId(),
          school.getSchoolName(),
          school.getCountryCode(),
          school.getStartedOn(),
          school.getEndedOn(),
          school.getVersion());
    }
  }

  public record EmploymentHistorySummary(
      UUID id,
      String employerName,
      String positionTitle,
      LocalDate startedOn,
      LocalDate endedOn,
      boolean current,
      String responsibilities,
      long version) {
    static EmploymentHistorySummary from(ApplicantEmploymentHistory value) {
      return new EmploymentHistorySummary(
          value.getId(),
          value.getEmployerName(),
          value.getPositionTitle(),
          value.getStartedOn(),
          value.getEndedOn(),
          value.isCurrent(),
          value.getResponsibilities(),
          value.getVersion());
    }
  }

  public record RefereeSummary(
      UUID id,
      String fullName,
      String title,
      String organisation,
      String positionTitle,
      String expertise,
      String relationshipToApplicant,
      String email,
      String phoneNumber,
      String workPhoneNumber,
      String postalAddress,
      String verificationStatus,
      UUID referenceDocumentId,
      String rejectionReason,
      String invitationStatus,
      boolean countsTowardsRequirement,
      Instant invitedAt,
      String referenceRelationshipToApplicant,
      Integer yearsKnown,
      String recommendation,
      String referenceComments,
      Instant referenceSubmittedAt,
      UUID invitationId,
      Long invitationVersion,
      Instant reviewedAt,
      UUID reviewedByUserId,
      long version) {
    static RefereeSummary from(
        ApplicationRefereeNomination nomination,
        ApplicantRefereeInvitation invitation,
        boolean includeConfidentialResponse,
        Instant viewedAt) {
      ApplicantReferee value = nomination.getReferee();
      boolean submittedResponseVisible =
          includeConfidentialResponse
              && invitation != null
              && invitation.getStatus() == ApplicantRefereeInvitation.Status.SUBMITTED;
      return new RefereeSummary(
          value.getId(),
          value.getFullName(),
          value.getTitle(),
          value.getOrganisation(),
          value.getPositionTitle(),
          nomination.getExpertise(),
          nomination.getRelationshipToApplicant(),
          value.getEmail(),
          value.getPhoneNumber(),
          value.getWorkPhoneNumber(),
          value.getPostalAddress(),
          invitation == null ? "PENDING" : invitation.getReviewDecision().name(),
          submittedResponseVisible ? invitation.getLetterDocumentId() : null,
          includeConfidentialResponse && invitation != null ? invitation.getReviewNote() : null,
          invitation == null ? "NOT_SENT" : invitation.statusAt(viewedAt).name(),
          invitation != null && invitation.countsTowardsRequirement(),
          invitation == null ? null : invitation.getSentAt(),
          submittedResponseVisible ? invitation.getRelationshipToApplicant() : null,
          submittedResponseVisible ? invitation.getYearsKnown() : null,
          submittedResponseVisible ? invitation.getRecommendation().name() : null,
          submittedResponseVisible ? invitation.getComments() : null,
          invitation == null ? null : invitation.getSubmittedAt(),
          includeConfidentialResponse && invitation != null ? invitation.getId() : null,
          includeConfidentialResponse && invitation != null ? invitation.getVersion() : null,
          invitation == null ? null : invitation.getReviewedAt(),
          includeConfidentialResponse && invitation != null
              ? invitation.getReviewedByUserId()
              : null,
          value.getVersion());
    }
  }

  public record QualificationSittingSummary(
      UUID id,
      UUID schoolAttendanceId,
      String level,
      ReferenceOption examBody,
      String institutionName,
      String centreNumber,
      String candidateNumber,
      Integer yearWritten,
      Integer durationMonths,
      UUID countryId,
      UUID documentId,
      String awardTypeCode,
      String qualificationName,
      String verificationStatus,
      UUID verifiedByUserId,
      Instant verifiedAt,
      String rejectionReason,
      List<QualificationResultSummary> results,
      long version) {}

  public record QualificationResultSummary(
      UUID id,
      ReferenceOption examBody,
      Integer yearWritten,
      ReferenceOption subject,
      String subjectNameSnapshot,
      String grade,
      BigDecimal mark,
      BigDecimal points,
      String pointsExclusionReason,
      Boolean principalSubject,
      String resultStatus,
      long version) {}

  public record QualificationReferenceData(
      List<ReferenceOption> examBodies,
      List<SubjectReferenceOption> oLevelSubjects,
      List<SubjectReferenceOption> aLevelSubjects,
      List<SubjectReferenceOption> otherSubjects,
      List<GradeReferenceOption> oLevelGrades,
      List<GradeReferenceOption> aLevelGrades) {}

  public record QualificationReferenceManagementData(
      List<SubjectReferenceOption> oLevelSubjects,
      List<SubjectReferenceOption> aLevelSubjects,
      List<GradeReferenceOption> oLevelGrades,
      List<GradeReferenceOption> aLevelGrades) {}

  public record ReferenceOption(UUID id, String code, String name, Boolean scienceSubject) {}

  public record SubjectReferenceOption(
      UUID id,
      String code,
      String name,
      String subjectGroupCode,
      boolean scienceSubject,
      boolean mathematicsSubject,
      boolean englishSubject,
      boolean active,
      long version) {}

  public record GradeReferenceOption(
      UUID id, String grade, BigDecimal points, boolean pass, int sortOrder, long version) {}

  public record VerificationQueue(
      List<ApplicationSectionVerificationRow> applicationSections,
      List<QualificationSittingVerificationRow> qualifications,
      List<ApplicationDocumentVerificationRow> documents) {}

  public record ApplicationSectionVerificationRow(
      UUID applicationId,
      String applicationNumber,
      String applicantName,
      String sectionCode,
      String sectionName,
      String status,
      String completionSummary,
      long version) {}

  public record QualificationSittingVerificationRow(
      UUID applicationId,
      String applicationNumber,
      String applicantName,
      QualificationSittingSummary qualification) {}

  public record ApplicationDocumentVerificationRow(
      UUID applicationId,
      String applicationNumber,
      String applicantName,
      ApplicationDocumentRegister documents) {}
}
