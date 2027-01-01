package zw.ac.uz.emhare.admissions.application;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.admissions.application.ApplicationStartOptionsSummary.AdmissionIntakeOption;
import zw.ac.uz.emhare.admissions.application.ApplicationStartOptionsSummary.ApplicantCategoryOption;
import zw.ac.uz.emhare.admissions.application.ApplicationStartOptionsSummary.ApplicationFeeOption;
import zw.ac.uz.emhare.admissions.application.ApplicationStartOptionsSummary.ApplicationRouteOption;
import zw.ac.uz.emhare.admissions.application.ApplicationStartOptionsSummary.ApplicationSectionOption;
import zw.ac.uz.emhare.admissions.application.ApplicationStartOptionsSummary.ApplicationTypeOption;
import zw.ac.uz.emhare.admissions.application.ApplicationStartOptionsSummary.EntryOption;
import zw.ac.uz.emhare.admissions.application.ApplicationStartOptionsSummary.ProgrammeOption;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeProgrammeMappingRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeSectionRepository;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.AcademicAdmissionsIntake;
import zw.ac.uz.emhare.common.web.ApplicantCategoryLookup;

@Service
public class ApplicantApplicationConfigurationService {

  private final ApplicantCategoryLookup categories;
  private final AcademicSetupCatalogueClient academic;
  private final AdmissionsIntakeProjectionService admissionsIntakeProjectionService;
  private final ApplicationTypeRepository applicationTypeRepository;
  private final ApplicationTypeSectionRepository applicationTypeSectionRepository;
  private final ApplicationTypeProgrammeMappingRepository programmeMappingRepository;

  public ApplicantApplicationConfigurationService(
      ApplicantCategoryLookup categories,
      AcademicSetupCatalogueClient academic,
      AdmissionsIntakeProjectionService admissionsIntakeProjectionService,
      ApplicationTypeRepository applicationTypeRepository,
      ApplicationTypeSectionRepository applicationTypeSectionRepository,
      ApplicationTypeProgrammeMappingRepository programmeMappingRepository) {
    this.categories = categories;
    this.academic = academic;
    this.admissionsIntakeProjectionService = admissionsIntakeProjectionService;
    this.applicationTypeRepository = applicationTypeRepository;
    this.applicationTypeSectionRepository = applicationTypeSectionRepository;
    this.programmeMappingRepository = programmeMappingRepository;
  }

  @Transactional
  public ApplicationStartOptionsSummary getStartOptions(String applicantCategoryValue) {
    var active = categories.active();
    String applicantCategory =
        ApplicantCategoryLookup.requireActive(active, applicantCategoryValue);

    List<AcademicAdmissionsIntake> openIntakes =
        admissionsIntakeProjectionService.openIntakes().stream()
            .sorted(
                Comparator.comparing((AcademicAdmissionsIntake value) -> value.endsOn())
                    .thenComparing(value -> value.name()))
            .toList();
    List<AdmissionIntakeOption> intakes =
        openIntakes.stream().map(this::toAdmissionIntakeOption).toList();

    List<ApplicationType> activeApplicationTypes =
        applicationTypeRepository.findAll().stream()
            .filter(ApplicationType::isActive)
            .sorted(Comparator.comparing(ApplicationType::getName))
            .toList();
    List<ApplicationTypeOption> applicationTypes =
        activeApplicationTypes.stream().map(this::toApplicationTypeOption).toList();

    List<ApplicationRouteOption> routes =
        activeApplicationTypes.stream()
            .flatMap(applicationType -> routeOptions(applicationType, openIntakes))
            .filter(route -> !route.programmes().isEmpty())
            .toList();

    return new ApplicationStartOptionsSummary(
        applicantCategory, options(active), intakes, applicationTypes, routes);
  }

  public List<ApplicantCategoryOption> getApplicantCategories() {
    return options(categories.active());
  }

  public List<ApplicantCategoryOption> categoriesFor(String code) {
    var active = categories.active();
    ApplicantCategoryLookup.requireActive(active, code);
    return options(active);
  }

  private List<ApplicantCategoryOption> options(List<ApplicantCategoryLookup.Category> active) {
    return active.stream()
        .map(category -> new ApplicantCategoryOption(category.id(), category.name()))
        .toList();
  }

  private AdmissionIntakeOption toAdmissionIntakeOption(AcademicAdmissionsIntake intake) {
    List<ProgrammeOption> programmes =
        intake.programmes().stream().map(this::programmeOption).toList();
    return new AdmissionIntakeOption(
        intake.intakeId(),
        intake.code(),
        intake.name(),
        intake.startsOn(),
        intake.endsOn(),
        intake.maximumProgrammeChoices(),
        programmes);
  }

  private Stream<ApplicationRouteOption> routeOptions(
      ApplicationType applicationType, List<AcademicAdmissionsIntake> intakes) {
    var selection =
        RouteProgrammeSelection.load(applicationType, programmeMappingRepository)
            .eligibleIds(academic);
    return intakes.stream().map(intake -> routeOption(applicationType, intake, selection));
  }

  private ApplicationRouteOption routeOption(
      ApplicationType applicationType, AcademicAdmissionsIntake intake, Set<UUID> selection) {
    List<ProgrammeOption> programmes =
        intake.programmes().stream()
            .filter(programme -> selection.contains(programme.programmeId()))
            .map(this::programmeOption)
            .toList();
    return new ApplicationRouteOption(
        applicationType.getId(),
        applicationType.getCode(),
        applicationType.getName(),
        intake.intakeId(),
        intake.code(),
        intake.name(),
        intake.maximumProgrammeChoices(),
        programmes);
  }

  private ProgrammeOption programmeOption(
      zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.AcademicProgrammeOption
          programme) {
    return new ProgrammeOption(
        programme.programmeId(),
        programme.programmeVersionId(),
        programme.programmeCode(),
        programme.programmeName(),
        programme.awardName(),
        programme.owningAcademicUnitName(),
        programme.programmeVersionCode(),
        programme.programmeTypeCode(),
        programme.programmeTypeName(),
        programme.programmeLevelCode(),
        programme.programmeLevelName(),
        programme.minimumEntryOptionSelections(),
        programme.maximumEntryOptionSelections(),
        programme.entryOptions().stream()
            .map(
                option ->
                    new EntryOption(
                        option.id(),
                        option.code(),
                        option.name(),
                        option.description(),
                        option.sortOrder()))
            .toList());
  }

  ApplicationTypeOption toApplicationTypeOption(ApplicationType applicationType) {
    return new ApplicationTypeOption(
        applicationType.getId(),
        applicationType.getCode(),
        applicationType.getName(),
        applicationType.supportsEntryTypes(),
        applicationType.requiresEmploymentHistory(),
        applicationType.requiresReferees(),
        resolveApplicationFeeOption(applicationType),
        sectionOptions(applicationType));
  }

  private ApplicationFeeOption resolveApplicationFeeOption(ApplicationType applicationType) {
    boolean financeResolutionRequired =
        "FEE_STRUCTURE".equals(applicationType.getFeePolicyStatus());
    return new ApplicationFeeOption(
        financeResolutionRequired, applicationType.getFeePolicyStatus(), null, null);
  }

  private List<ApplicationSectionOption> sectionOptions(ApplicationType applicationType) {
    List<ApplicationSectionOption> configuredSections =
        applicationTypeSectionRepository
            .findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderBySortOrderAsc(
                applicationType.getId())
            .stream()
            .map(
                section ->
                    new ApplicationSectionOption(
                        section.getSectionCode(),
                        section.getSectionName(),
                        section.isRequired(),
                        section.isRepeatable(),
                        section.getMinimumRecords(),
                        section.getSortOrder()))
            .toList();
    if (!configuredSections.isEmpty()) return configuredSections;
    return ApplicationSectionTemplate.defaults(applicationType).stream()
        .map(
            section ->
                new ApplicationSectionOption(
                    section.code(),
                    section.name(),
                    section.required(),
                    section.repeatable(),
                    section.minimumRecords(),
                    section.sortOrder()))
        .toList();
  }
}
