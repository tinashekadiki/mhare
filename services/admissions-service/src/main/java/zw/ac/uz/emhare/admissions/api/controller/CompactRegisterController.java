package zw.ac.uz.emhare.admissions.api.controller;

import static zw.ac.uz.emhare.common.persistence.CompactRecord.field;

import jakarta.persistence.EntityManager;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import zw.ac.uz.emhare.admissions.application.AdmissionsWorkItemService;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionDecisionCorrection;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionOffer;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionQualificationRequirementGroup;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionQualificationRequirementItem;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionRequirementSet;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionSubject;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionSubjectRequirement;
import zw.ac.uz.emhare.admissions.domain.model.Applicant;
import zw.ac.uz.emhare.admissions.domain.model.Application;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeDocumentRequirement;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeSection;
import zw.ac.uz.emhare.admissions.domain.model.GradingScaleValue;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.common.persistence.CompactRecord;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;

/** Details and recorded revisions for the service's administrative registers. @author Tinashe K */
@RestController
@Transactional(readOnly = true)
@RequestMapping("/api/admissions/compact-records")
public class CompactRegisterController {
  private static final Map<String, CompactRecord> RECORDS =
      Map.ofEntries(
          Map.entry(
              "applicants",
              CompactRecord.of(
                  Applicant.class,
                  "Applicant",
                  field("Name", Applicant::getDisplayName),
                  field("Applicant number", Applicant::getApplicantNumber),
                  field("Last name", Applicant::getLastName),
                  field("Middle names", Applicant::getMiddleNames),
                  field("Applicant category code", Applicant::getApplicantCategoryCode),
                  field("Title code", Applicant::getTitleCode),
                  field("Gender code", Applicant::getGenderCode),
                  field("Marital status code", Applicant::getMaritalStatusCode),
                  field("Disability status code", Applicant::getDisabilityStatusCode),
                  field("Sponsor type code", Applicant::getSponsorTypeCode))),
          Map.entry(
              "applications",
              CompactRecord.of(
                  Application.class,
                  "Application",
                  field("Application number", Application::getApplicationNumber),
                  field("Status", Application::getStatus),
                  field("Withdrawal requested at", Application::getWithdrawalRequestedAt),
                  field("Withdrawn at", Application::getWithdrawnAt),
                  field("Reference letter required", Application::isReferenceLetterRequired),
                  field("Research case", Application::isResearchCase),
                  field(
                      "Professional achievements declared none",
                      Application::isProfessionalAchievementsDeclaredNone),
                  field("Sections complete", Application::isSectionsComplete),
                  field("Declaration accepted at", Application::getDeclarationAcceptedAt),
                  field("Declaration version", Application::getDeclarationVersion))),
          Map.entry(
              "admission-requirement-sets",
              CompactRecord.of(
                  AdmissionRequirementSet.class,
                  "Admission requirement set",
                  field("Status", AdmissionRequirementSet::getStatus),
                  field("Version code", AdmissionRequirementSet::getVersionCode),
                  field("Effective from", AdmissionRequirementSet::getEffectiveFrom),
                  field("Effective to", AdmissionRequirementSet::getEffectiveTo),
                  field("Minimum total points", AdmissionRequirementSet::getMinimumTotalPoints),
                  field("Male cutoff points", AdmissionRequirementSet::getMaleCutoffPoints),
                  field("Female cutoff points", AdmissionRequirementSet::getFemaleCutoffPoints),
                  field("Requires english", AdmissionRequirementSet::isRequiresEnglish),
                  field(
                      "Requires mathematics or science",
                      AdmissionRequirementSet::isRequiresMathematicsOrScience),
                  field("Requires mathematics", AdmissionRequirementSet::isRequiresMathematics))),
          Map.entry(
              "admission-subject-requirements",
              CompactRecord.of(
                  AdmissionSubjectRequirement.class,
                  "Admission subject requirement",
                  field("Sort order", AdmissionSubjectRequirement::getSortOrder),
                  field("Level", AdmissionSubjectRequirement::getLevel),
                  field("Subject group code", AdmissionSubjectRequirement::getSubjectGroupCode),
                  field("Requirement type", AdmissionSubjectRequirement::getRequirementType),
                  field("Minimum grade", AdmissionSubjectRequirement::getMinimumGrade),
                  field("Minimum points", AdmissionSubjectRequirement::getMinimumPoints),
                  field("Minimum count", AdmissionSubjectRequirement::getMinimumCount),
                  field("Weight", AdmissionSubjectRequirement::getWeight))),
          Map.entry(
              "admission-qualification-groups",
              CompactRecord.of(
                  AdmissionQualificationRequirementGroup.class,
                  "Admission qualification group",
                  field("Name", AdmissionQualificationRequirementGroup::getName),
                  field("Sort order", AdmissionQualificationRequirementGroup::getSortOrder),
                  field("Group code", AdmissionQualificationRequirementGroup::getGroupCode),
                  field(
                      "Minimum satisfied items",
                      AdmissionQualificationRequirementGroup::getMinimumSatisfiedItems))),
          Map.entry(
              "admission-qualification-items",
              CompactRecord.of(
                  AdmissionQualificationRequirementItem.class,
                  "Admission qualification item",
                  field("Sort order", AdmissionQualificationRequirementItem::getSortOrder),
                  field(
                      "Qualification level",
                      AdmissionQualificationRequirementItem::getQualificationLevel),
                  field("Minimum count", AdmissionQualificationRequirementItem::getMinimumCount),
                  field(
                      "Minimum total points",
                      AdmissionQualificationRequirementItem::getMinimumTotalPoints),
                  field(
                      "Minimum duration months",
                      AdmissionQualificationRequirementItem::getMinimumDurationMonths))),
          Map.entry(
              "application-types",
              CompactRecord.of(
                  ApplicationType.class,
                  "Application type",
                  field("Name", ApplicationType::getName),
                  field("Code", ApplicationType::getCode),
                  field("Reference letter required", ApplicationType::isReferenceLetterRequired),
                  field("Research only", ApplicationType::isResearchOnly),
                  field("Status", ApplicationType::getRegisterStatus),
                  field("Finance fee structure code", ApplicationType::getFinanceFeeStructureCode),
                  field("Finance fee structure name", ApplicationType::getFinanceFeeStructureName),
                  field("Fee policy status", ApplicationType::getFeePolicyStatus),
                  field("Fee policy decided at", ApplicationType::getFeePolicyDecidedAt))),
          Map.entry(
              "application-type-sections",
              CompactRecord.of(
                  ApplicationTypeSection.class,
                  "Application type section",
                  field("Section name", ApplicationTypeSection::getSectionName),
                  field("Section code", ApplicationTypeSection::getSectionCode),
                  field("Sort order", ApplicationTypeSection::getSortOrder),
                  field("Required", ApplicationTypeSection::isRequired),
                  field("Repeatable", ApplicationTypeSection::isRepeatable),
                  field("Minimum records", ApplicationTypeSection::getMinimumRecords),
                  field("Active", ApplicationTypeSection::isActive))),
          Map.entry(
              "application-document-requirements",
              CompactRecord.of(
                  ApplicationTypeDocumentRequirement.class,
                  "Application document requirement",
                  field("Requirement name", ApplicationTypeDocumentRequirement::getRequirementName),
                  field("Requirement code", ApplicationTypeDocumentRequirement::getRequirementCode),
                  field("Sort order", ApplicationTypeDocumentRequirement::getSortOrder),
                  field("Required", ApplicationTypeDocumentRequirement::isRequired),
                  field(
                      "Capture section code",
                      ApplicationTypeDocumentRequirement::getCaptureSectionCode),
                  field("Active", ApplicationTypeDocumentRequirement::isActive))),
          Map.entry(
              "admission-offers",
              CompactRecord.of(
                  AdmissionOffer.class,
                  "Admission offer",
                  field("Programme name", AdmissionOffer::getProgrammeName),
                  field("Programme code", AdmissionOffer::getProgrammeCode),
                  field("Status", AdmissionOffer::getStatus),
                  field("Offer number", AdmissionOffer::getOfferNumber),
                  field("Offer type", AdmissionOffer::getOfferType),
                  field("Conditions text", AdmissionOffer::getConditionsText),
                  field("Acceptance deadline", AdmissionOffer::getAcceptanceDeadline),
                  field("Registration date", AdmissionOffer::getRegistrationDate),
                  field("Orientation date", AdmissionOffer::getOrientationDate),
                  field("Commencement date", AdmissionOffer::getCommencementDate))),
          Map.entry(
              "qualification-subjects",
              CompactRecord.of(
                  AdmissionSubject.class,
                  "Qualification subject",
                  field("Name", AdmissionSubject::getName),
                  field("Code", AdmissionSubject::getCode),
                  field("Level", AdmissionSubject::getLevel),
                  field("Subject group code", AdmissionSubject::getSubjectGroupCode),
                  field("Active", AdmissionSubject::isActive),
                  field("Science subject", AdmissionSubject::isScienceSubject),
                  field("Mathematics subject", AdmissionSubject::isMathematicsSubject),
                  field("English subject", AdmissionSubject::isEnglishSubject))),
          Map.entry(
              "qualification-grade-values",
              CompactRecord.of(
                  GradingScaleValue.class,
                  "Qualification grade value",
                  field("Sort order", GradingScaleValue::getSortOrder),
                  field("Grade", GradingScaleValue::getGrade),
                  field("Points", GradingScaleValue::getPoints),
                  field("Pass", GradingScaleValue::isPass))));

  private static final CompactRecord CORRECTION =
      CompactRecord.of(
          AdmissionDecisionCorrection.class,
          "Admission correction",
          field("Decision state", AdmissionDecisionCorrection::state),
          field("Application ID", AdmissionDecisionCorrection::applicationId),
          field("Original status", AdmissionDecisionCorrection::originalStatus),
          field("Requested at", AdmissionDecisionCorrection::requestedAt),
          field("Decided at", AdmissionDecisionCorrection::decidedAt),
          field("Decision reason", AdmissionDecisionCorrection::decisionReason));

  private final EntityManager entityManager;
  private final AdmissionsWorkItemService cases;
  private final CoreIdentityClient identity;

  public CompactRegisterController(
      EntityManager entityManager, AdmissionsWorkItemService cases, CoreIdentityClient identity) {
    this.entityManager = entityManager;
    this.cases = cases;
    this.identity = identity;
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_CASE_READ', 'PERM_ADMISSIONS_APPLICATION_REVIEW')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"ADMISSIONS_CASE_READ", "ADMISSIONS_APPLICATION_REVIEW"})
  @GetMapping("/{kind:applicants}/{id}")
  public CompactRecord.Result readApplicants(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"ADMISSIONS_APPLICATION_REVIEW"})
  @GetMapping(
      "/{kind:admission-requirement-sets|admission-subject-requirements|admission-qualification-groups|admission-qualification-items}/{id}")
  public CompactRecord.Result readApplications(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_SETUP_MANAGE', 'PERM_ACADEMIC_SETUP_INTAKE_OPEN')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"ADMISSIONS_SETUP_MANAGE", "ACADEMIC_SETUP_INTAKE_OPEN"})
  @GetMapping(
      "/{kind:application-types|application-type-sections|application-document-requirements}/{id}")
  public CompactRecord.Result readApplicationTypes(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_ADMISSIONS_OFFER_MANAGE')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"ADMISSIONS_OFFER_MANAGE"})
  @GetMapping("/{kind:admission-offers}/{id}")
  public CompactRecord.Result readAdmissionOffers(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_ADMISSIONS_SETUP_MANAGE')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"ADMISSIONS_SETUP_MANAGE"})
  @GetMapping("/{kind:qualification-subjects|qualification-grade-values}/{id}")
  public CompactRecord.Result readQualificationSubjects(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_APPLICATION_REVIEW', 'PERM_ADMISSIONS_CASE_READ',"
          + " 'PERM_ADMISSIONS_RESEARCH_CASE_READ', 'PERM_ADMISSIONS_ACADEMIC_UNIT_RECOMMEND')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        "ADMISSIONS_APPLICATION_REVIEW",
        "ADMISSIONS_CASE_READ",
        "ADMISSIONS_RESEARCH_CASE_READ",
        "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND"
      })
  @GetMapping("/applications/{id}")
  public CompactRecord.Result readApplication(
      Authentication authentication,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    cases.requireReadableCase(id, identity.syncCurrentUser(authentication));
    return RECORDS.get("applications").read(entityManager, id, audit);
  }

  @PreAuthorize("hasAuthority('PERM_STUDENT_RECORDS_ADMISSION_CORRECTION_CONFIRM')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"STUDENT_RECORDS_ADMISSION_CORRECTION_CONFIRM"})
  @GetMapping("/registry-corrections/{id}")
  public CompactRecord.Result readRegistryHandoff(
      @PathVariable UUID id, @RequestParam(defaultValue = "false") boolean audit) {
    return readHandoff(id, true, audit);
  }

  @PreAuthorize("hasAuthority('PERM_FINANCE_ADMISSION_CORRECTION_CONFIRM')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"FINANCE_ADMISSION_CORRECTION_CONFIRM"})
  @GetMapping("/finance-corrections/{id}")
  public CompactRecord.Result readFinanceHandoff(
      @PathVariable UUID id, @RequestParam(defaultValue = "false") boolean audit) {
    return readHandoff(id, false, audit);
  }

  private CompactRecord.Result readHandoff(UUID id, boolean registry, boolean audit) {
    var correction = entityManager.find(AdmissionDecisionCorrection.class, id);
    var expected = registry ? "AWAITING_REGISTRY" : "AWAITING_FINANCE";
    if (correction == null
        || correction.getDeletedAt() != null
        || (!expected.equals(correction.state()) && correction.acknowledgement(registry) == null)
        || entityManager.find(Application.class, correction.applicationId()) == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Record unavailable");
    }
    return CORRECTION.read(entityManager, id, audit);
  }
}
