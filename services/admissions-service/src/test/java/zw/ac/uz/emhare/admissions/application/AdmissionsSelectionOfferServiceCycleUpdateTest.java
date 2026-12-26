package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionCycle;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionRequirementSet;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionSubject;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionSubjectRequirement;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeDocumentRequirement;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeDocumentRequirementCategory;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeSection;
import zw.ac.uz.emhare.admissions.domain.model.RequirementSetStatus;
import zw.ac.uz.emhare.admissions.domain.model.SubjectLevel;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AcademicReviewAssignmentRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionCycleArchiveSummaryRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionCycleRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionOfferRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionQualificationRequirementGroupRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionQualificationRequirementItemRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionRequirementSetRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionSubjectRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionSubjectRequirementRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationEvaluationRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationProgrammeChoiceRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationStatusEventRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeDocumentRequirementCategoryRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeDocumentRequirementRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeSectionRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.OfferBatchRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.OfferConditionRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.OfferDispatchRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.OfferResponseRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.OfferStatusEventRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.SelectionDecisionRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.SelectionRoundRepository;
import zw.ac.uz.emhare.admissions.integration.AdmissionsIntegrationOutboxService;

/**
 * @author Tinashe K
 */
@ExtendWith(MockitoExtension.class)
class AdmissionsSelectionOfferServiceCycleUpdateTest {

  @Mock private AdmissionCycleRepository admissionCycleRepository;
  @Mock private AdmissionsIntakeProjectionService admissionsIntakeProjectionService;
  @Mock private AdmissionCycleArchiveSummaryRepository admissionCycleArchiveSummaryRepository;
  @Mock private ApplicationTypeRepository applicationTypeRepository;

  @Mock
  private ApplicationTypeDocumentRequirementRepository applicationTypeDocumentRequirementRepository;

  @Mock
  private ApplicationTypeDocumentRequirementCategoryRepository
      applicationTypeDocumentRequirementCategoryRepository;

  @Mock private ApplicationTypeSectionRepository applicationTypeSectionRepository;
  @Mock private ApplicationRepository applicationRepository;
  @Mock private ApplicationProgrammeChoiceRepository programmeChoiceRepository;
  @Mock private AdmissionRequirementSetRepository requirementSetRepository;
  @Mock private AdmissionQualificationRequirementGroupRepository qualificationGroupRepository;
  @Mock private AdmissionQualificationRequirementItemRepository qualificationItemRepository;
  @Mock private AdmissionSubjectRepository subjectRepository;
  @Mock private AdmissionSubjectRequirementRepository subjectRequirementRepository;
  @Mock private ApplicationEvaluationRepository evaluationRepository;
  @Mock private QualificationEligibilityService qualificationEligibilityService;
  @Mock private AdvancedAdmissionRuleEvaluator advancedRuleEvaluator;
  @Mock private ApplicationStatusEventRepository applicationStatusEventRepository;
  @Mock private SelectionRoundRepository selectionRoundRepository;
  @Mock private SelectionDecisionRepository selectionDecisionRepository;
  @Mock private AcademicReviewAssignmentRepository academicReviewAssignmentRepository;
  @Mock private OfferBatchRepository offerBatchRepository;
  @Mock private AdmissionOfferRepository offerRepository;
  @Mock private OfferConditionRepository offerConditionRepository;
  @Mock private OfferDispatchRepository offerDispatchRepository;
  @Mock private OfferResponseRepository offerResponseRepository;
  @Mock private OfferStatusEventRepository offerStatusEventRepository;
  @Mock private AdmissionsIntegrationOutboxService integrationOutboxService;
  @Mock private ObjectMapper objectMapper;
  @Mock private Clock clock;

  @Mock private ApplicationDocumentDefaults documentDefaults;
  @InjectMocks private AdmissionsSelectionOfferService service;

  @Test
  void updatesDraftCycleThroughTheGovernedServiceBoundary() {
    UUID admissionCycleId = UUID.randomUUID();
    UUID academicYearId = UUID.randomUUID();
    UUID intakeId = UUID.randomUUID();
    AdmissionCycle cycle =
        new AdmissionCycle(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "JAN27",
            "January 2027 Cycle",
            Instant.parse("2027-01-01T00:00:00Z"),
            Instant.parse("2027-01-31T23:59:00Z"));
    when(admissionCycleRepository.findById(admissionCycleId)).thenReturn(Optional.of(cycle));
    when(admissionCycleRepository.saveAndFlush(cycle)).thenReturn(cycle);

    AdmissionCycleSummary result =
        service.updateAdmissionCycle(
            admissionCycleId,
            academicYearId,
            intakeId,
            "AUG27",
            "August 2027 Cycle",
            Instant.parse("2027-03-01T06:00:00Z"),
            Instant.parse("2027-04-30T15:00:00Z"),
            5,
            null,
            "Corrected cycle dates after calendar approval.",
            0);

    assertThat(result.academicYearId()).isEqualTo(academicYearId);
    assertThat(result.intakeId()).isEqualTo(intakeId);
    assertThat(result.code()).isEqualTo("AUG27");
    assertThat(result.maximumProgrammeChoices()).isEqualTo(5);
    assertThat(result.changeReason()).isEqualTo("Corrected cycle dates after calendar approval.");
    verify(admissionCycleRepository).saveAndFlush(cycle);
  }

  @Test
  void createsAnInactiveApplicationTypeUntilAdmissionsActivatesIt() {
    ApplicationType applicationType =
        new ApplicationType("POSTGRAD", "Postgraduate", true, true, false);
    when(applicationTypeRepository.codeReserved("POSTGRAD")).thenReturn(false);
    when(applicationTypeRepository.saveAndFlush(
            org.mockito.ArgumentMatchers.any(ApplicationType.class)))
        .thenReturn(applicationType);

    when(documentDefaults.requirements())
        .thenReturn(ApplicantCategoryFixtures.DOCUMENT_DEFAULTS.requirements());
    ApplicationTypeSummary result =
        service.createApplicationType(
            " postgrad ", "Postgraduate", true, true, null, null, null, false);

    assertThat(result.code()).isEqualTo("POSTGRAD");
    assertThat(result.requiresEmploymentHistory()).isTrue();
    assertThat(result.requiresReferees()).isTrue();
    assertThat(result.active()).isFalse();
    verify(applicationTypeDocumentRequirementRepository)
        .saveAllAndFlush(
            org.mockito.ArgumentMatchers.argThat(
                requirements -> {
                  List<ApplicationTypeDocumentRequirement> requirementList =
                      java.util.stream.StreamSupport.stream(requirements.spliterator(), false)
                          .toList();
                  return requirementList.size() == 4
                      && requirementList.stream()
                          .anyMatch(
                              requirement ->
                                  "NATIONAL_ID".equals(requirement.getRequirementCode())
                                      && requirement.isRequired()
                                      && "PERSONAL_DETAILS"
                                          .equals(requirement.getCaptureSectionCode()))
                      && requirementList.stream()
                          .anyMatch(
                              requirement ->
                                  "BIRTH_CERTIFICATE".equals(requirement.getRequirementCode())
                                      && requirement.isRequired()
                                      && "PERSONAL_DETAILS"
                                          .equals(requirement.getCaptureSectionCode()))
                      && requirementList.stream()
                          .anyMatch(
                              requirement ->
                                  "PASSPORT".equals(requirement.getRequirementCode())
                                      && requirement.isRequired()
                                      && "PERSONAL_DETAILS"
                                          .equals(requirement.getCaptureSectionCode()))
                      && requirementList.stream()
                          .anyMatch(
                              requirement ->
                                  "ACADEMIC_QUALIFICATION_EVIDENCE"
                                          .equals(requirement.getRequirementCode())
                                      && requirement.isRequired());
                }));
    verify(applicationTypeDocumentRequirementCategoryRepository)
        .saveAllAndFlush(
            org.mockito.ArgumentMatchers.argThat(
                categories -> {
                  List<ApplicationTypeDocumentRequirementCategory> categoryList =
                      java.util.stream.StreamSupport.stream(categories.spliterator(), false)
                          .toList();
                  return categoryList.size() == 5
                      && categoryList.stream()
                          .filter(
                              category ->
                                  "NATIONAL_ID"
                                      .equals(
                                          category.getDocumentRequirement().getRequirementCode()))
                          .map(ApplicationTypeDocumentRequirementCategory::getApplicantCategoryCode)
                          .toList()
                          .equals(List.of("LOCAL"))
                      && categoryList.stream()
                          .filter(
                              category ->
                                  "BIRTH_CERTIFICATE"
                                      .equals(
                                          category.getDocumentRequirement().getRequirementCode()))
                          .map(ApplicationTypeDocumentRequirementCategory::getApplicantCategoryCode)
                          .toList()
                          .equals(List.of("LOCAL"))
                      && categoryList.stream()
                          .filter(
                              category ->
                                  "PASSPORT"
                                      .equals(
                                          category.getDocumentRequirement().getRequirementCode()))
                          .map(ApplicationTypeDocumentRequirementCategory::getApplicantCategoryCode)
                          .toList()
                          .equals(List.of("SADC", "INTERNATIONAL", "CLE"));
                }));
    verify(applicationTypeSectionRepository)
        .saveAllAndFlush(
            org.mockito.ArgumentMatchers.argThat(
                sections -> {
                  List<ApplicationTypeSection> sectionList =
                      java.util.stream.StreamSupport.stream(sections.spliterator(), false).toList();
                  return sectionList.size() == 9
                      && sectionList.stream().allMatch(ApplicationTypeSection::isRequired)
                      && sectionList.stream()
                          .anyMatch(
                              section -> "EMPLOYMENT_HISTORY".equals(section.getSectionCode()))
                      && sectionList.stream()
                          .anyMatch(
                              section ->
                                  "REFEREES".equals(section.getSectionCode())
                                      && section.getMinimumRecords() == 2);
                }));
  }

  @Test
  void persistsGovernedSubjectAndMinimumGradeRequirements() {
    UUID programmeId = UUID.randomUUID();
    UUID applicationTypeId = UUID.randomUUID();
    UUID subjectId = UUID.randomUUID();
    ApplicationType applicationType =
        new ApplicationType("UNDERGRAD", "Undergraduate", false, false, false);
    AdmissionSubject mathematics =
        new AdmissionSubject("MATH", "Mathematics", SubjectLevel.A_LEVEL, "MATHEMATICS", false);
    ReflectionTestUtils.setField(mathematics, "id", subjectId);
    when(applicationTypeRepository.findById(applicationTypeId))
        .thenReturn(Optional.of(applicationType));
    when(subjectRepository.findByIdAndDeletedAtIsNull(subjectId))
        .thenReturn(Optional.of(mathematics));
    when(requirementSetRepository.saveAndFlush(
            org.mockito.ArgumentMatchers.any(AdmissionRequirementSet.class)))
        .thenAnswer(
            invocation -> {
              AdmissionRequirementSet value = invocation.getArgument(0);
              ReflectionTestUtils.setField(value, "id", UUID.randomUUID());
              return value;
            });

    service.createRequirementSet(
        null,
        programmeId,
        applicationTypeId,
        null,
        "MATH-1",
        java.time.LocalDate.parse("2026-08-01"),
        null,
        null,
        null,
        null,
        false,
        false,
        false,
        false,
        null,
        null,
        List.of(
            new AdmissionsSelectionOfferService.SubjectRequirementInput(
                "A_LEVEL", subjectId, null, "COMPULSORY", "C", null, 1, null, 1)),
        List.of());

    verify(subjectRequirementRepository)
        .saveAll(
            org.mockito.ArgumentMatchers.argThat(
                requirements -> {
                  AdmissionSubjectRequirement requirement = requirements.iterator().next();
                  return requirement.getSubject().getId().equals(subjectId)
                      && "C".equals(requirement.getMinimumGrade())
                      && requirement.getLevel() == SubjectLevel.A_LEVEL;
                }));
  }

  @Test
  void rejectsActivationOutsideTheAtomicRouteConfigurationEndpoint() {
    UUID applicationTypeId = UUID.randomUUID();
    ApplicationType applicationType =
        new ApplicationType("UNDERGRAD", "Undergraduate", false, false, false);
    when(applicationTypeRepository.findById(applicationTypeId))
        .thenReturn(Optional.of(applicationType));
    assertThatThrownBy(
            () ->
                service.updateApplicationType(
                    applicationTypeId,
                    "Undergraduate applications",
                    false,
                    false,
                    null,
                    null,
                    null,
                    true,
                    "Admissions approved this route for applicant use.",
                    0))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("atomic route-configuration");
  }

  @Test
  void rejectsAnApplicationTypeUpdateBasedOnAStaleVersion() {
    UUID applicationTypeId = UUID.randomUUID();
    ApplicationType applicationType =
        new ApplicationType("TRANSFER", "Transfer", false, false, false);
    when(applicationTypeRepository.findById(applicationTypeId))
        .thenReturn(Optional.of(applicationType));

    assertThatThrownBy(
            () ->
                service.updateApplicationType(
                    applicationTypeId,
                    "Transfer applicants",
                    false,
                    false,
                    null,
                    null,
                    null,
                    false,
                    "Activate the approved transfer route.",
                    9))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("changed by another user");
  }

  @Test
  void approvingNewRequirementSetRetiresOverlappingApprovedVersion() {
    UUID requirementSetId = UUID.randomUUID();
    UUID programmeId = UUID.randomUUID();
    UUID applicationTypeId = UUID.randomUUID();
    UUID admissionCycleId = UUID.randomUUID();
    UUID actorUserId = UUID.randomUUID();
    ApplicationType applicationType =
        new ApplicationType("UNDERGRAD", "Undergraduate", false, false);
    ReflectionTestUtils.setField(applicationType, "id", applicationTypeId);
    AdmissionCycle admissionCycle =
        new AdmissionCycle(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "AUG27",
            "August 2027",
            Instant.parse("2027-01-01T00:00:00Z"),
            Instant.parse("2027-03-31T23:59:00Z"));
    ReflectionTestUtils.setField(admissionCycle, "id", admissionCycleId);
    AdmissionRequirementSet previous =
        new AdmissionRequirementSet(
            programmeId,
            applicationType,
            admissionCycle,
            "2027.1",
            java.time.LocalDate.parse("2027-01-01"),
            null,
            new java.math.BigDecimal("8.00"),
            null,
            null,
            true,
            false,
            null,
            null);
    ReflectionTestUtils.setField(previous, "id", UUID.randomUUID());
    previous.approve(actorUserId, Instant.parse("2026-12-01T00:00:00Z"));
    AdmissionRequirementSet replacement =
        new AdmissionRequirementSet(
            programmeId,
            applicationType,
            admissionCycle,
            "2027.2",
            java.time.LocalDate.parse("2027-02-01"),
            null,
            new java.math.BigDecimal("10.00"),
            null,
            null,
            true,
            true,
            null,
            null);
    ReflectionTestUtils.setField(replacement, "id", requirementSetId);
    when(requirementSetRepository.findById(requirementSetId)).thenReturn(Optional.of(replacement));
    when(requirementSetRepository.findApprovedForRouteForUpdate(
            programmeId, applicationTypeId, admissionCycle.getIntakeId()))
        .thenReturn(List.of(previous));
    when(clock.instant()).thenReturn(Instant.parse("2027-01-15T10:00:00Z"));
    when(requirementSetRepository.saveAndFlush(replacement)).thenReturn(replacement);

    AdmissionRequirementSetSummary approved =
        service.approveRequirementSet(requirementSetId, actorUserId);

    assertThat(approved.status()).isEqualTo("APPROVED");
    assertThat(approved.requiresMathematicsOrScience()).isTrue();
    assertThat(previous.getStatus()).isEqualTo(RequirementSetStatus.RETIRED);
    verify(requirementSetRepository).saveAllAndFlush(List.of(previous));
  }
}
