package zw.ac.uz.emhare.academicsetup.application;

import static zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.AcademicSetupOverview;
import static zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.AdmissionsCatalogue;
import static zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.AdmissionsIntakeOption;
import static zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.AdmissionsProgrammeOption;
import static zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.CurriculumModuleSummary;
import static zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.ProgrammeVersionSummary;
import static zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.RegistrationCatalogue;
import static zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.RegistrationModuleOption;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicOfferingStatus;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicPeriod;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicYear;
import zw.ac.uz.emhare.academicsetup.domain.model.CalendarStatus;
import zw.ac.uz.emhare.academicsetup.domain.model.CurriculumModule;
import zw.ac.uz.emhare.academicsetup.domain.model.CurriculumModuleRequirement;
import zw.ac.uz.emhare.academicsetup.domain.model.Intake;
import zw.ac.uz.emhare.academicsetup.domain.model.ModuleOfferingPolicy;
import zw.ac.uz.emhare.academicsetup.domain.model.Programme;
import zw.ac.uz.emhare.academicsetup.domain.model.ProgrammeVersion;
import zw.ac.uz.emhare.academicsetup.domain.model.ProgrammeVersionStatus;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.AcademicPeriodRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.AcademicYearRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.CurriculumModuleRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.CurriculumModuleRequirementRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.IntakeProgrammeLevelTargetRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.IntakeProgrammeTargetRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.IntakeRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.ModuleOfferingPolicyRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.ProgrammeRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.ProgrammeVersionRepository;
import zw.ac.uz.emhare.common.persistence.DeletedRecords;

/**
 * Read-only academic catalogues consumed by Admissions, Registration, and setup screens. @author
 * Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class AcademicCatalogueQueryService {

  @PersistenceContext private EntityManager entityManager;

  private final AcademicYearRepository academicYearRepository;
  private final AcademicPeriodRepository academicPeriodRepository;
  private final IntakeRepository intakeRepository;
  private final IntakeProgrammeLevelTargetRepository intakeProgrammeLevelTargetRepository;
  private final IntakeProgrammeTargetRepository intakeProgrammeTargetRepository;
  private final ProgrammeRepository programmeRepository;
  private final ProgrammeVersionRepository programmeVersionRepository;
  private final CurriculumModuleRepository curriculumModuleRepository;
  private final zw.ac.uz.emhare.academicsetup.infrastructure.persistence
          .IntakeProgrammeOfferDatesRepository
      offerDates;
  private final Clock clock;
  private CurriculumModuleRequirementRepository curriculumModuleRequirementRepository;
  private ModuleOfferingPolicyRepository moduleOfferingPolicyRepository;

  public AcademicCatalogueQueryService(
      AcademicYearRepository academicYearRepository,
      AcademicPeriodRepository academicPeriodRepository,
      IntakeRepository intakeRepository,
      IntakeProgrammeLevelTargetRepository intakeProgrammeLevelTargetRepository,
      IntakeProgrammeTargetRepository intakeProgrammeTargetRepository,
      ProgrammeRepository programmeRepository,
      ProgrammeVersionRepository programmeVersionRepository,
      CurriculumModuleRepository curriculumModuleRepository,
      zw.ac.uz.emhare.academicsetup.infrastructure.persistence.IntakeProgrammeOfferDatesRepository
          offerDates,
      Clock clock) {
    this.academicYearRepository = academicYearRepository;
    this.academicPeriodRepository = academicPeriodRepository;
    this.intakeRepository = intakeRepository;
    this.intakeProgrammeLevelTargetRepository = intakeProgrammeLevelTargetRepository;
    this.intakeProgrammeTargetRepository = intakeProgrammeTargetRepository;
    this.programmeRepository = programmeRepository;
    this.programmeVersionRepository = programmeVersionRepository;
    this.curriculumModuleRepository = curriculumModuleRepository;
    this.clock = clock;
    this.offerDates = offerDates;
  }

  @Autowired
  void setRegistrationRuleRepositories(
      CurriculumModuleRequirementRepository requirementRepository,
      ModuleOfferingPolicyRepository offeringPolicyRepository) {
    this.curriculumModuleRequirementRepository = requirementRepository;
    this.moduleOfferingPolicyRepository = offeringPolicyRepository;
  }

  public AcademicSetupOverview overview() {
    // Each branch returns aggregates only. A single snapshot keeps all card counts consistent.
    var rows =
        entityManager
            .createQuery(
                """
select 'programme' as kind, cast(p.status as string) as label, count(p) as amount, 0L as secondary, 0 as position
  from Programme p group by p.status
union all
select 'unit', t.name, count(u), 0L, t.levelOrder
  from AcademicUnitType t left join AcademicUnit u on u.academicUnitType=t and u.status=ACTIVE
  where t.status=ACTIVE group by t.id,t.name,t.levelOrder
union all
select 'units', '', count(u), 0L, 0 from AcademicUnit u where u.status=ACTIVE
union all
select 'modules', '', count(m) filter (where m.status=ACTIVE), count(m) filter (where m.status<>ACTIVE), 0 from AcademicModule m
union all
select 'intakes', '', count(i) filter (where i.status=OPEN), count(i) filter (where i.status=DRAFT), 0 from Intake i
union all
select 'periods', '', count(p) filter (where p.status=OPEN), count(p) filter (where p.status=DRAFT), 0 from AcademicPeriod p
union all
select 'years', '', count(y), 0L, 0 from AcademicYear y where y.status=DRAFT
order by 5,2
""",
                Object[].class)
            .getResultList();
    Map<String, Long> statuses = new LinkedHashMap<>();
    var unitCounts = new java.util.ArrayList<AcademicSetupResponses.UnitCount>();
    long units = 0, modules = 0, intakes = 0, periods = 0, drafts = 0, inactive = 0;
    for (var row : rows) {
      String label = (String) row[1];
      long count = (Long) row[2], secondary = (Long) row[3];
      switch ((String) row[0]) {
        case "programme" -> {
          statuses.put(label, count);
          if (!"ACTIVE".equals(label)) inactive += count;
        }
        case "unit" -> unitCounts.add(new AcademicSetupResponses.UnitCount(label, count));
        case "units" -> units = count;
        case "modules" -> {
          modules = count;
          inactive += secondary;
        }
        case "intakes" -> {
          intakes = count;
          drafts += secondary;
        }
        case "periods" -> {
          periods = count;
          drafts += secondary;
        }
        case "years" -> drafts += count;
      }
    }
    return new AcademicSetupOverview(
        units,
        statuses.getOrDefault("ACTIVE", 0L),
        modules,
        intakes,
        periods,
        drafts,
        inactive,
        statuses,
        unitCounts);
  }

  public List<ProgrammeVersionSummary> programmeVersions(UUID programmeId) {
    requireProgramme(programmeId);
    return programmeVersionRepository
        .findAllByProgrammeIdOrderByEffectiveFromDesc(programmeId)
        .stream()
        .map(this::programmeVersionSummary)
        .toList();
  }

  public List<CurriculumModuleSummary> curriculum(UUID programmeVersionId) {
    requireProgrammeVersion(programmeVersionId);
    return curriculumModuleRepository
        .findAllByProgrammeVersionIdOrderByPeriodNumberAscSortOrderAsc(programmeVersionId)
        .stream()
        .map(AcademicSetupSummaryMapper::curriculumModule)
        .toList();
  }

  public List<CurriculumModuleSummary> deletedCurriculumModules(UUID programmeVersionId) {
    requireProgrammeVersion(programmeVersionId);
    return DeletedRecords.include(
        entityManager,
        () ->
            curriculumModuleRepository
                .findAllByProgrammeVersionIdAndDeletedAtIsNotNullOrderByPeriodNumberAscSortOrderAsc(
                    programmeVersionId)
                .stream()
                .map(AcademicSetupSummaryMapper::curriculumModule)
                .toList());
  }

  public AdmissionsCatalogue admissionsCatalogue(UUID academicYearId, UUID intakeId) {
    AcademicYear academicYear = requireAcademicYear(academicYearId);
    Intake intake = requireIntake(intakeId);
    if (academicYear.getStatus() != CalendarStatus.OPEN) {
      throw new IllegalStateException("Academic year is not open for admissions.");
    }
    if (!intake.getAcademicYear().getId().equals(academicYearId)) {
      throw new IllegalArgumentException("Intake does not belong to the selected academic year.");
    }
    if (intake.getStatus() != CalendarStatus.OPEN) {
      throw new IllegalStateException("Intake is not open for admissions.");
    }
    return new AdmissionsCatalogue(
        academicYear.getId(),
        academicYear.getName(),
        intake.getId(),
        intake.getCode(),
        intake.getName(),
        intake.getStartsOn(),
        intake.getEndsOn(),
        programmesForAdmissionsIntake(intake, true));
  }

  public List<AdmissionsIntakeOption> openAdmissionsIntakes() {
    LocalDate today = LocalDate.now(clock);
    return intakeRepository.findAllByOrderByStartsOnDesc().stream()
        .filter(intake -> intake.getStatus() == CalendarStatus.OPEN)
        .filter(intake -> intake.getAcademicYear().getStatus() == CalendarStatus.OPEN)
        .filter(
            intake -> !today.isBefore(intake.getStartsOn()) && !today.isAfter(intake.getEndsOn()))
        .map(this::admissionsIntakeOption)
        .toList();
  }

  public AdmissionsIntakeOption admissionsIntake(UUID intakeId) {
    return admissionsIntakeOption(requireIntake(intakeId));
  }

  public RegistrationCatalogue registrationCatalogue(
      UUID academicPeriodId, UUID programmeVersionId, UUID programmeId, int periodNumber) {
    if ((programmeVersionId == null) == (programmeId == null)) {
      throw new IllegalArgumentException(
          "Specify either a programme or an assigned curriculum version.");
    }
    if (periodNumber < 1) {
      throw new IllegalArgumentException("Programme period number must be at least one.");
    }
    AcademicPeriod academicPeriod = requireAcademicPeriod(academicPeriodId);
    if (academicPeriod.getStatus() != CalendarStatus.OPEN) {
      throw new IllegalStateException("Academic period is not open for registration.");
    }
    ProgrammeVersion programmeVersion =
        programmeVersionId == null
            ? approvedCurriculumAt(programmeId, academicPeriod.getStartDate())
            : requireProgrammeVersion(programmeVersionId);
    if (programmeVersion.getStatus() != ProgrammeVersionStatus.APPROVED) {
      throw new IllegalStateException(
          "Only an approved programme version can be used for registration.");
    }
    if (programmeVersion.getProgramme().getStatus() != AcademicOfferingStatus.ACTIVE) {
      throw new IllegalStateException("Programme is not active for registration.");
    }
    List<RegistrationModuleOption> modules =
        curriculumModuleRepository
            .findAllByProgrammeVersionIdOrderByPeriodNumberAscSortOrderAsc(programmeVersion.getId())
            .stream()
            .filter(module -> module.getPeriodNumber() == periodNumber)
            .map(
                module -> {
                  List<AcademicSetupResponses.RegistrationModuleRequirement> requirements =
                      curriculumModuleRequirementRepository == null
                          ? List.of()
                          : curriculumModuleRequirementRepository
                              .findAllByCurriculumModuleIdAndStatusAndDeletedAtIsNull(
                                  module.getId(), CurriculumModuleRequirement.Status.ACTIVE)
                              .stream()
                              .map(
                                  requirement ->
                                      new AcademicSetupResponses.RegistrationModuleRequirement(
                                          requirement.getRequiredCurriculumModule().getId(),
                                          requirement
                                              .getRequiredCurriculumModule()
                                              .getAcademicModule()
                                              .getId(),
                                          requirement
                                              .getRequiredCurriculumModule()
                                              .getAcademicModule()
                                              .getCode(),
                                          requirement.getRequirementType().name(),
                                          requirement.getMinimumMark()))
                              .toList();
                  ModuleOfferingPolicy offering =
                      moduleOfferingPolicyRepository == null
                          ? null
                          : moduleOfferingPolicyRepository
                              .findByAcademicPeriodIdAndCurriculumModuleIdAndStatusAndDeletedAtIsNull(
                                  academicPeriodId,
                                  module.getId(),
                                  ModuleOfferingPolicy.Status.ACTIVE)
                              .orElse(null);
                  return new RegistrationModuleOption(
                      module.getId(),
                      module.getAcademicModule().getId(),
                      module.getAcademicModule().getCode(),
                      module.getAcademicModule().getName(),
                      module.getModuleType(),
                      module.getCreditValue(),
                      module.getMinimumMarkRequired(),
                      module.getSortOrder(),
                      requirements,
                      offering == null ? null : offering.getCapacityLimit(),
                      offering == null ? "[]" : offering.getTimetableSlotsJson(),
                      offering == null ? null : offering.getVersion());
                })
            .toList();
    if (modules.isEmpty()) {
      throw new IllegalStateException(
          "The approved programme version has no curriculum Modules for this period.");
    }
    Programme programme = programmeVersion.getProgramme();
    return new RegistrationCatalogue(
        academicPeriod.getId(),
        academicPeriod.getCode(),
        academicPeriod.getName(),
        academicPeriod.getStartDate(),
        academicPeriod.getEndDate(),
        programmeVersion.getId(),
        programme.getId(),
        programme.getCode(),
        programme.getName(),
        programmeVersion.getVersionCode(),
        programme.getOwningAcademicUnit().getId(),
        programme.getOwningAcademicUnit().getCode(),
        programme.getOwningAcademicUnit().getName(),
        programme.getProgrammeLevel().getId(),
        programme.getProgrammeLevel().getCode(),
        programme.getProgrammeLevel().getName(),
        periodNumber,
        modules);
  }

  private ProgrammeVersion approvedCurriculumAt(UUID programmeId, LocalDate date) {
    return programmeVersionRepository
        .findAllByProgrammeIdOrderByEffectiveFromDesc(programmeId)
        .stream()
        .filter(version -> version.getStatus() == ProgrammeVersionStatus.APPROVED)
        .filter(version -> !version.getEffectiveFrom().isAfter(date))
        .filter(
            version -> version.getEffectiveTo() == null || !version.getEffectiveTo().isBefore(date))
        .findFirst()
        .orElseThrow(
            () ->
                new IllegalStateException(
                    "No approved curriculum is effective for this programme at the start of the academic period."));
  }

  private AdmissionsIntakeOption admissionsIntakeOption(Intake intake) {
    return new AdmissionsIntakeOption(
        intake.getId(),
        intake.getAcademicYear().getId(),
        intake.getAcademicYear().getName(),
        intake.getCode(),
        intake.getName(),
        intake.getStartsOn(),
        intake.getEndsOn(),
        intake.getOfferAcceptanceDeadline(),
        intake.getRegistrationDate(),
        intake.getOrientationDate(),
        intake.getCommencementDate(),
        intake.getStatus(),
        intake.getMaximumProgrammeChoices(),
        programmesForAdmissionsIntake(intake, false),
        offerDates.findAllByIntakeIdOrderByProgrammeId(intake.getId()).stream()
            .map(row -> row.summary())
            .toList());
  }

  private List<AdmissionsProgrammeOption> programmesForAdmissionsIntake(
      Intake intake, boolean requireEligibility) {
    Set<UUID> programmeLevelIds =
        intakeProgrammeLevelTargetRepository
            .findAllByIntakeIdWithProgrammeLevels(intake.getId())
            .stream()
            .map(target -> target.getProgrammeLevel().getId())
            .collect(Collectors.toSet());
    if (programmeLevelIds.isEmpty()) {
      if (requireEligibility)
        throw new IllegalStateException("Intake programme eligibility is not configured.");
      return List.of();
    }
    Set<UUID> specificProgrammeIds =
        Set.copyOf(intakeProgrammeTargetRepository.findConfiguredProgrammeIds(intake.getId()));
    Map<UUID, ProgrammeVersion> approvedVersions =
        programmeVersionRepository.findAdmissionsCatalogueVersions(intake.getStartsOn()).stream()
            .collect(
                Collectors.toMap(version -> version.getProgramme().getId(), version -> version));
    return programmeRepository.findActiveInLevels(programmeLevelIds).stream()
        .filter(
            programme ->
                specificProgrammeIds.isEmpty() || specificProgrammeIds.contains(programme.getId()))
        .map(
            programme ->
                admissionsProgrammeOption(programme, approvedVersions.get(programme.getId())))
        .toList();
  }

  private AdmissionsProgrammeOption admissionsProgrammeOption(
      Programme programme, ProgrammeVersion version) {
    return new AdmissionsProgrammeOption(
        programme.getId(),
        programme.getCode(),
        programme.getName(),
        programme.getAwardName(),
        version == null ? null : version.getId(),
        version == null ? null : version.getVersionCode(),
        programme.getOwningAcademicUnit().getId(),
        programme.getOwningAcademicUnit().getName(),
        programme.getMinimumDurationPeriods(),
        programme.getMaximumDurationPeriods(),
        programme.getProgrammeType().getId(),
        programme.getProgrammeType().getCode(),
        programme.getProgrammeType().getName(),
        programme.getProgrammeLevel().getId(),
        programme.getProgrammeLevel().getCode(),
        programme.getProgrammeLevel().getName(),
        version == null ? 0 : version.getMinimumEntryOptionSelections(),
        version == null ? 0 : version.getMaximumEntryOptionSelections(),
        version == null
            ? List.of()
            : version.getEntryOptions().stream()
                .map(
                    option ->
                        new AcademicSetupResponses.ProgrammeEntryOptionSummary(
                            option.getId(),
                            option.getCode(),
                            option.getName(),
                            option.getDescription(),
                            option.getSortOrder()))
                .toList());
  }

  private ProgrammeVersionSummary programmeVersionSummary(ProgrammeVersion value) {
    List<CurriculumModule> curriculum =
        curriculumModuleRepository.findAllByProgrammeVersionIdOrderByPeriodNumberAscSortOrderAsc(
            value.getId());
    BigDecimal totalCredits =
        curriculum.stream()
            .map(CurriculumModule::getCreditValue)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    return new ProgrammeVersionSummary(
        value.getId(),
        value.getProgramme().getId(),
        value.getProgramme().getCode(),
        value.getVersionCode(),
        value.getEffectiveFrom(),
        value.getEffectiveTo(),
        value.getStatus(),
        value.getApprovedByUserId(),
        value.getApprovedAt(),
        value.getVersion(),
        curriculum.size(),
        totalCredits);
  }

  private AcademicYear requireAcademicYear(UUID id) {
    return academicYearRepository
        .findById(id)
        .orElseThrow(() -> new IllegalArgumentException("Academic year not found."));
  }

  private AcademicPeriod requireAcademicPeriod(UUID id) {
    return academicPeriodRepository
        .findById(id)
        .orElseThrow(() -> new IllegalArgumentException("Academic period not found."));
  }

  private Intake requireIntake(UUID id) {
    return intakeRepository
        .findById(id)
        .orElseThrow(() -> new IllegalArgumentException("Intake not found."));
  }

  private Programme requireProgramme(UUID id) {
    return programmeRepository
        .findById(id)
        .filter(programme -> !programme.isDeleted())
        .orElseThrow(() -> new IllegalArgumentException("Programme not found."));
  }

  private ProgrammeVersion requireProgrammeVersion(UUID id) {
    return programmeVersionRepository
        .findById(id)
        .orElseThrow(() -> new IllegalArgumentException("Programme version not found."));
  }
}
