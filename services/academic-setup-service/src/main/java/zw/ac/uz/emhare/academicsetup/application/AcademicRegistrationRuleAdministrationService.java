package zw.ac.uz.emhare.academicsetup.application;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.CreateModuleOfferingPolicy;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.CreateModuleRequirement;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.ModuleOfferingPolicySummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.ModuleRequirementSummary;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicPeriod;
import zw.ac.uz.emhare.academicsetup.domain.model.CurriculumModule;
import zw.ac.uz.emhare.academicsetup.domain.model.CurriculumModuleRequirement;
import zw.ac.uz.emhare.academicsetup.domain.model.ModuleOfferingPolicy;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.AcademicPeriodRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.CurriculumModuleRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.CurriculumModuleRequirementRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.ModuleOfferingPolicyRepository;
import zw.ac.uz.emhare.common.persistence.AuditDescription;

/** Governs Academic Setup-owned registration rules and Module offerings. @author Tinashe K */
@Service
public class AcademicRegistrationRuleAdministrationService {
  private final CurriculumModuleRepository curriculumModules;
  private final AcademicPeriodRepository academicPeriods;
  private final CurriculumModuleRequirementRepository requirements;
  private final ModuleOfferingPolicyRepository offerings;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public AcademicRegistrationRuleAdministrationService(
      CurriculumModuleRepository curriculumModules,
      AcademicPeriodRepository academicPeriods,
      CurriculumModuleRequirementRepository requirements,
      ModuleOfferingPolicyRepository offerings,
      ObjectMapper objectMapper,
      Clock clock) {
    this.curriculumModules = curriculumModules;
    this.academicPeriods = academicPeriods;
    this.requirements = requirements;
    this.offerings = offerings;
    this.objectMapper = objectMapper;
    this.clock = clock;
  }

  @Transactional
  public ModuleRequirementSummary createRequirement(CreateModuleRequirement command) {
    CurriculumModule module = requireCurriculumModule(command.curriculumModuleId());
    CurriculumModule required = requireCurriculumModule(command.requiredCurriculumModuleId());
    CurriculumModuleRequirement created =
        requirements.saveAndFlush(
            new CurriculumModuleRequirement(
                module,
                required,
                command.requirementType(),
                command.minimumMark(),
                AuditDescription.routine(command.reason(), "Module requirement created.")));
    return requirementSummary(created);
  }

  @Transactional
  public ModuleRequirementSummary activateRequirement(
      UUID requirementId, long expectedVersion, UUID actorUserId) {
    CurriculumModuleRequirement requirement =
        requirements
            .findByIdAndDeletedAtIsNull(requirementId)
            .orElseThrow(() -> new IllegalArgumentException("Module requirement was not found."));
    requirement.activate(actorUserId, clock.instant(), expectedVersion);
    return requirementSummary(requirements.saveAndFlush(requirement));
  }

  @Transactional
  public ModuleOfferingPolicySummary createOffering(CreateModuleOfferingPolicy command) {
    AcademicPeriod period =
        academicPeriods
            .findById(command.academicPeriodId())
            .orElseThrow(() -> new IllegalArgumentException("Academic period was not found."));
    CurriculumModule module = requireCurriculumModule(command.curriculumModuleId());
    ModuleOfferingPolicy created =
        offerings.saveAndFlush(
            new ModuleOfferingPolicy(
                period,
                module,
                command.capacityLimit(),
                toJson(command.timetableSlots()),
                AuditDescription.routine(command.reason(), "Module offering policy created.")));
    return offeringSummary(created);
  }

  @Transactional
  public ModuleOfferingPolicySummary activateOffering(
      UUID offeringId, long expectedVersion, UUID actorUserId) {
    ModuleOfferingPolicy offering =
        offerings
            .findByIdAndDeletedAtIsNull(offeringId)
            .orElseThrow(
                () -> new IllegalArgumentException("Module offering policy was not found."));
    offering.activate(actorUserId, clock.instant(), expectedVersion);
    return offeringSummary(offerings.saveAndFlush(offering));
  }

  @Transactional(readOnly = true)
  public List<ModuleRequirementSummary> requirements(UUID programmeVersionId) {
    return requirements
        .findAllByCurriculumModuleProgrammeVersionIdAndDeletedAtIsNullOrderByCurriculumModuleSortOrderAsc(
            programmeVersionId)
        .stream()
        .map(this::requirementSummary)
        .toList();
  }

  @Transactional(readOnly = true)
  public List<ModuleOfferingPolicySummary> offerings(
      UUID academicPeriodId, UUID programmeVersionId) {
    return offerings
        .findAllByAcademicPeriodIdAndCurriculumModuleProgrammeVersionIdAndDeletedAtIsNullOrderByCurriculumModuleSortOrderAsc(
            academicPeriodId, programmeVersionId)
        .stream()
        .map(this::offeringSummary)
        .toList();
  }

  private CurriculumModule requireCurriculumModule(UUID id) {
    return curriculumModules
        .findById(id)
        .orElseThrow(() -> new IllegalArgumentException("Curriculum Module was not found."));
  }

  private String toJson(Object value) {
    try {
      return objectMapper.writeValueAsString(value == null ? List.of() : value);
    } catch (JacksonException exception) {
      throw new IllegalArgumentException("Timetable slots could not be serialized.", exception);
    }
  }

  private ModuleRequirementSummary requirementSummary(CurriculumModuleRequirement requirement) {
    return new ModuleRequirementSummary(
        requirement.getId(),
        requirement.getCurriculumModule().getId(),
        requirement.getCurriculumModule().getAcademicModule().getCode(),
        requirement.getRequiredCurriculumModule().getId(),
        requirement.getRequiredCurriculumModule().getAcademicModule().getCode(),
        requirement.getRequirementType(),
        requirement.getMinimumMark(),
        requirement.getStatus(),
        requirement.getReason(),
        requirement.getCreatedByUserId(),
        requirement.getApprovedByUserId(),
        requirement.getApprovedAt(),
        requirement.getVersion());
  }

  private ModuleOfferingPolicySummary offeringSummary(ModuleOfferingPolicy offering) {
    return new ModuleOfferingPolicySummary(
        offering.getId(),
        offering.getAcademicPeriod().getId(),
        offering.getCurriculumModule().getId(),
        offering.getCurriculumModule().getAcademicModule().getCode(),
        offering.getCapacityLimit(),
        offering.getTimetableSlotsJson(),
        offering.getStatus(),
        offering.getReason(),
        offering.getCreatedByUserId(),
        offering.getApprovedByUserId(),
        offering.getApprovedAt(),
        offering.getVersion());
  }
}
