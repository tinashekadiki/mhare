package zw.ac.uz.emhare.academicsetup.api.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import zw.ac.uz.emhare.academicsetup.*;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicOfferingStatus;
import zw.ac.uz.emhare.academicsetup.domain.model.CalendarStatus;
import zw.ac.uz.emhare.academicsetup.domain.model.CurriculumModuleType;
import zw.ac.uz.emhare.academicsetup.domain.model.ProgrammeVersionStatus;
import zw.ac.uz.emhare.academicsetup.domain.model.ReferenceStatus;

/**
 * @author Tinashe K
 */
public final class AcademicSetupResponses {

  private AcademicSetupResponses() {}

  public record AcademicUnitTypeSummary(
      UUID id,
      String code,
      String name,
      int levelOrder,
      boolean leafAllowed,
      ReferenceStatus status,
      long version) {}

  public record AcademicUnitSummary(
      UUID id,
      UUID academicUnitTypeId,
      String academicUnitTypeCode,
      UUID parentId,
      String code,
      String name,
      ReferenceStatus status,
      String legacyFacultyCode,
      String legacyDepartmentCode,
      long version) {}

  public record AcademicYearSummary(
      UUID id,
      String name,
      LocalDate startDate,
      LocalDate endDate,
      CalendarStatus status,
      String changeReason,
      long version) {}

  public record AcademicPeriodTypeSummary(
      UUID id,
      String code,
      String name,
      int sortOrder,
      ReferenceStatus status,
      String changeReason,
      long version) {}

  public record AcademicPeriodSummary(
      UUID id,
      UUID academicYearId,
      String academicYearName,
      UUID academicPeriodTypeId,
      String academicPeriodTypeName,
      String code,
      String name,
      LocalDate startDate,
      LocalDate endDate,
      CalendarStatus status,
      String changeReason,
      long version) {}

  public record IntakeSummary(
      UUID id,
      UUID academicYearId,
      String academicYearName,
      String code,
      String name,
      LocalDate startsOn,
      LocalDate endsOn,
      Instant offerAcceptanceDeadline,
      LocalDate registrationDate,
      LocalDate orientationDate,
      LocalDate commencementDate,
      CalendarStatus status,
      int maximumProgrammeChoices,
      String changeReason,
      List<IntakeProgrammeLevelSummary> programmeLevels,
      List<IntakeProgrammeSummary> specificProgrammes,
      boolean allProgrammesInSelectedLevels,
      long version) {}

  public record IntakeProgrammeLevelSummary(UUID id, String code, String name) {}

  public record IntakeProgrammeSummary(
      UUID id, String code, String name, UUID programmeLevelId, String programmeLevelName) {}

  public record AdmissionsCatalogue(
      UUID academicYearId,
      String academicYearName,
      UUID intakeId,
      String intakeCode,
      String intakeName,
      LocalDate intakeStartsOn,
      LocalDate intakeEndsOn,
      List<AdmissionsProgrammeOption> programmes) {}

  public record AdmissionsIntakeOption(
      UUID intakeId,
      UUID academicYearId,
      String academicYearName,
      String code,
      String name,
      LocalDate startsOn,
      LocalDate endsOn,
      Instant offerAcceptanceDeadline,
      LocalDate registrationDate,
      LocalDate orientationDate,
      LocalDate commencementDate,
      CalendarStatus status,
      int maximumProgrammeChoices,
      List<AdmissionsProgrammeOption> programmes,
      List<zw.ac.uz.emhare.common.admissions.ProgrammeOfferDates> programmeOfferDates) {}

  public record AdmissionsProgrammeOption(
      UUID programmeId,
      String programmeCode,
      String programmeName,
      String awardName,
      UUID programmeVersionId,
      String programmeVersionCode,
      UUID owningAcademicUnitId,
      String owningAcademicUnitName,
      int minimumDurationPeriods,
      int maximumDurationPeriods,
      UUID programmeTypeId,
      String programmeTypeCode,
      String programmeTypeName,
      UUID programmeLevelId,
      String programmeLevelCode,
      String programmeLevelName,
      int minimumEntryOptionSelections,
      int maximumEntryOptionSelections,
      List<ProgrammeEntryOptionSummary> entryOptions) {
    public AdmissionsProgrammeOption(
        UUID programmeId,
        String programmeCode,
        String programmeName,
        String awardName,
        UUID programmeVersionId,
        String programmeVersionCode,
        UUID owningAcademicUnitId,
        String owningAcademicUnitName,
        int minimumDurationPeriods,
        int maximumDurationPeriods) {
      this(
          programmeId,
          programmeCode,
          programmeName,
          awardName,
          programmeVersionId,
          programmeVersionCode,
          owningAcademicUnitId,
          owningAcademicUnitName,
          minimumDurationPeriods,
          maximumDurationPeriods,
          null,
          null,
          null,
          null,
          null,
          null,
          0,
          0,
          List.of());
    }
  }

  public record ProgrammeEntryOptionSummary(
      UUID id, String code, String name, String description, int sortOrder) {}

  public record RegistrationCatalogue(
      UUID academicPeriodId,
      String academicPeriodCode,
      String academicPeriodName,
      LocalDate academicPeriodStartsOn,
      LocalDate academicPeriodEndsOn,
      UUID programmeVersionId,
      UUID programmeId,
      String programmeCode,
      String programmeName,
      String programmeVersionCode,
      UUID owningAcademicUnitId,
      String owningAcademicUnitCode,
      String owningAcademicUnitName,
      UUID programmeLevelId,
      String programmeLevelCode,
      String programmeLevelName,
      int periodNumber,
      List<RegistrationModuleOption> modules) {}

  public record RegistrationModuleOption(
      UUID curriculumModuleId,
      UUID moduleId,
      String moduleCode,
      String moduleName,
      CurriculumModuleType moduleType,
      BigDecimal creditValue,
      BigDecimal minimumMarkRequired,
      int sortOrder,
      List<RegistrationModuleRequirement> requirements,
      Integer capacityLimit,
      String timetableSlotsJson,
      Long offeringPolicyVersion) {}

  public record RegistrationModuleRequirement(
      UUID requiredCurriculumModuleId,
      UUID requiredModuleId,
      String requiredModuleCode,
      String requirementType,
      BigDecimal minimumMark) {}

  public record ProgrammeLevelSummary(
      UUID id, String code, String name, int sortOrder, ReferenceStatus status, long version) {}

  public record ProgrammeTypeSummary(
      UUID id, String code, String name, ReferenceStatus status, long version) {}

  public record ProgrammeSummary(
      UUID id,
      String code,
      String name,
      String awardName,
      UUID owningAcademicUnitId,
      String owningAcademicUnitName,
      UUID programmeTypeId,
      String programmeTypeName,
      UUID programmeLevelId,
      String programmeLevelName,
      int minimumDurationPeriods,
      int maximumDurationPeriods,
      AcademicOfferingStatus status,
      String legacyProgrammeCode,
      String changeReason,
      long version) {}

  public record ProgrammeHierarchyResolution(
      UUID programmeId,
      String programmeCode,
      String programmeName,
      AcademicUnitSummary owningAcademicUnit,
      AcademicUnitSummary highestAcademicUnit,
      List<AcademicUnitSummary> ancestorPath) {}

  public record ProgrammeVersionSummary(
      UUID id,
      UUID programmeId,
      String programmeCode,
      String versionCode,
      LocalDate effectiveFrom,
      LocalDate effectiveTo,
      ProgrammeVersionStatus status,
      UUID approvedByUserId,
      Instant approvedAt,
      long version,
      long curriculumModuleCount,
      BigDecimal totalCredits) {}

  public record AcademicModuleSummary(
      UUID id,
      String code,
      String name,
      String description,
      UUID owningAcademicUnitId,
      String owningAcademicUnitName,
      BigDecimal creditValue,
      int academicLevel,
      AcademicOfferingStatus status,
      String legacyCourseCode,
      long version) {}

  public record CurriculumModuleSummary(
      UUID id,
      UUID programmeVersionId,
      UUID moduleId,
      String moduleCode,
      String moduleName,
      int periodNumber,
      CurriculumModuleType moduleType,
      BigDecimal creditValue,
      BigDecimal minimumMarkRequired,
      int sortOrder,
      long version) {}

  public record CurriculumModuleUsageSummary(
      UUID curriculumModuleId, long registrationCount, long resultCount, boolean removable) {}

  public record AcademicSetupOverview(
      long activeUnits,
      long activeProgrammes,
      long activeModules,
      long openIntakes,
      long openPeriods,
      long draftCalendarRecords,
      long inactiveCatalogueRecords,
      Map<String, Long> programmeStatusCounts,
      List<UnitCount> unitCounts) {}

  public record UnitCount(String label, long value) {}

  public record AcademicRegisterPage(
      List<Map<String, Object>> items,
      long totalElements,
      Long totalAllocations,
      BigDecimal totalCredits) {}
}
