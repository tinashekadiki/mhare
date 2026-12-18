package zw.ac.uz.emhare.academicsetup.api.controller;

import static zw.ac.uz.emhare.common.persistence.CompactRecord.field;

import jakarta.persistence.EntityManager;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicModule;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicPeriod;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicPeriodType;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicUnit;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicUnitType;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicYear;
import zw.ac.uz.emhare.academicsetup.domain.model.CurriculumModule;
import zw.ac.uz.emhare.academicsetup.domain.model.CurriculumModuleRequirement;
import zw.ac.uz.emhare.academicsetup.domain.model.Intake;
import zw.ac.uz.emhare.academicsetup.domain.model.ModuleOfferingPolicy;
import zw.ac.uz.emhare.academicsetup.domain.model.Programme;
import zw.ac.uz.emhare.academicsetup.domain.model.ProgrammeLevel;
import zw.ac.uz.emhare.academicsetup.domain.model.ProgrammeType;
import zw.ac.uz.emhare.academicsetup.domain.model.ProgrammeVersion;
import zw.ac.uz.emhare.common.persistence.CompactRecord;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/** Details and recorded revisions for the service's administrative registers. @author Tinashe K */
@RestController
@PermissionGroup(code = "ACADEMIC_SETUP", name = "Academic setup")
@Transactional(readOnly = true)
@RequestMapping("/api/academic/compact-records")
public class CompactRegisterController {
  private static final Map<String, CompactRecord> RECORDS =
      Map.ofEntries(
          Map.entry(
              "programmes",
              CompactRecord.of(
                  Programme.class,
                  "Programme",
                  field("Name", Programme::getName),
                  field("Code", Programme::getCode),
                  field("Status", Programme::getStatus),
                  field(
                      "Owning academic unit",
                      programme -> programme.getOwningAcademicUnit().getName()),
                  field("Award", Programme::getAwardName))),
          Map.entry(
              "modules",
              CompactRecord.of(
                  AcademicModule.class,
                  "Module",
                  field("Name", AcademicModule::getName),
                  field("Code", AcademicModule::getCode),
                  field("Status", AcademicModule::getStatus),
                  field("Owning academic unit", module -> module.getOwningAcademicUnit().getName()),
                  field("Credits", AcademicModule::getCreditValue))),
          Map.entry(
              "academic-units",
              CompactRecord.of(
                  AcademicUnit.class,
                  "Academic unit",
                  field("Name", AcademicUnit::getName),
                  field("Code", AcademicUnit::getCode),
                  field("Status", AcademicUnit::getStatus),
                  field(
                      "Parent code",
                      unit -> unit.getParent() == null ? null : unit.getParent().getCode()),
                  field("Legacy faculty code", AcademicUnit::getLegacyFacultyCode),
                  field("Legacy department code", AcademicUnit::getLegacyDepartmentCode))),
          Map.entry(
              "academic-unit-types",
              CompactRecord.of(
                  AcademicUnitType.class,
                  "Academic unit type",
                  field("Name", AcademicUnitType::getName),
                  field("Code", AcademicUnitType::getCode),
                  field("Status", AcademicUnitType::getStatus),
                  field("Level order", AcademicUnitType::getLevelOrder),
                  field("Leaf allowed", AcademicUnitType::isLeafAllowed))),
          Map.entry(
              "academic-years",
              CompactRecord.of(
                  AcademicYear.class,
                  "Academic year",
                  field("Name", AcademicYear::getName),
                  field("Status", AcademicYear::getStatus),
                  field("Start date", AcademicYear::getStartDate),
                  field("End date", AcademicYear::getEndDate))),
          Map.entry(
              "academic-period-types",
              CompactRecord.of(
                  AcademicPeriodType.class,
                  "Academic period type",
                  field("Name", AcademicPeriodType::getName),
                  field("Code", AcademicPeriodType::getCode),
                  field("Status", AcademicPeriodType::getStatus),
                  field("Sort order", AcademicPeriodType::getSortOrder))),
          Map.entry(
              "academic-periods",
              CompactRecord.of(
                  AcademicPeriod.class,
                  "Academic period",
                  field("Name", AcademicPeriod::getName),
                  field("Code", AcademicPeriod::getCode),
                  field("Status", AcademicPeriod::getStatus),
                  field("Start date", AcademicPeriod::getStartDate),
                  field("End date", AcademicPeriod::getEndDate))),
          Map.entry(
              "intakes",
              CompactRecord.of(
                  Intake.class,
                  "Intake",
                  field("Name", Intake::getName),
                  field("Code", Intake::getCode),
                  field("Starts on", Intake::getStartsOn),
                  field("Ends on", Intake::getEndsOn),
                  field("Status", Intake::getStatus),
                  field("Offer acceptance deadline", Intake::getOfferAcceptanceDeadline),
                  field("Registration date", Intake::getRegistrationDate),
                  field("Orientation date", Intake::getOrientationDate),
                  field("Commencement date", Intake::getCommencementDate),
                  field("Maximum programme choices", Intake::getMaximumProgrammeChoices))),
          Map.entry(
              "programme-levels",
              CompactRecord.of(
                  ProgrammeLevel.class,
                  "Programme level",
                  field("Name", ProgrammeLevel::getName),
                  field("Code", ProgrammeLevel::getCode),
                  field("Status", ProgrammeLevel::getStatus),
                  field("Sort order", ProgrammeLevel::getSortOrder))),
          Map.entry(
              "programme-types",
              CompactRecord.of(
                  ProgrammeType.class,
                  "Programme type",
                  field("Name", ProgrammeType::getName),
                  field("Code", ProgrammeType::getCode),
                  field("Status", ProgrammeType::getStatus))),
          Map.entry(
              "programme-versions",
              CompactRecord.of(
                  ProgrammeVersion.class,
                  "Programme version",
                  field("Status", ProgrammeVersion::getStatus),
                  field("Version code", ProgrammeVersion::getVersionCode),
                  field("Programme ID", row -> row.getProgramme().getId()),
                  field("Effective from", ProgrammeVersion::getEffectiveFrom),
                  field("Effective to", ProgrammeVersion::getEffectiveTo),
                  field("Approved at", ProgrammeVersion::getApprovedAt),
                  field(
                      "Minimum entry option selections",
                      ProgrammeVersion::getMinimumEntryOptionSelections),
                  field(
                      "Maximum entry option selections",
                      ProgrammeVersion::getMaximumEntryOptionSelections))),
          Map.entry(
              "curriculum-modules",
              CompactRecord.of(
                  CurriculumModule.class,
                  "Curriculum Module",
                  field("Module", (CurriculumModule row) -> row.getAcademicModule().getName()),
                  field("Module code", row -> row.getAcademicModule().getCode()),
                  field("Programme ID", row -> row.getProgrammeVersion().getProgramme().getId()),
                  field("Programme version ID", row -> row.getProgrammeVersion().getId()),
                  field("Status", row -> row.getProgrammeVersion().getStatus()),
                  field("Period number", CurriculumModule::getPeriodNumber),
                  field("Sort order", CurriculumModule::getSortOrder),
                  field("Module type", CurriculumModule::getModuleType),
                  field("Credit value", CurriculumModule::getCreditValue),
                  field("Minimum mark required", CurriculumModule::getMinimumMarkRequired))),
          Map.entry(
              "module-requirements",
              CompactRecord.of(
                  CurriculumModuleRequirement.class,
                  "Module requirement",
                  field("Status", CurriculumModuleRequirement::getStatus),
                  field("Requirement type", CurriculumModuleRequirement::getRequirementType),
                  field("Minimum mark", CurriculumModuleRequirement::getMinimumMark),
                  field("Approved at", CurriculumModuleRequirement::getApprovedAt))),
          Map.entry(
              "module-offering-policies",
              CompactRecord.of(
                  ModuleOfferingPolicy.class,
                  "Module offering policy",
                  field("Status", ModuleOfferingPolicy::getStatus),
                  field("Capacity limit", ModuleOfferingPolicy::getCapacityLimit),
                  field("Approved at", ModuleOfferingPolicy::getApprovedAt))));

  private final EntityManager entityManager;

  public CompactRegisterController(EntityManager entityManager) {
    this.entityManager = entityManager;
  }

  @RequiresPermission(value = "ACADEMIC_SETUP_PROGRAMME_READ", name = "Read programme details")
  @GetMapping("/programmes/{id}")
  public CompactRecord.Result readProgramme(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit,
      @RequestParam(defaultValue = "false") boolean includeDeleted) {
    return RECORDS.get("programmes").read(entityManager, id, audit, includeDeleted);
  }

  @RequiresPermission(value = "ACADEMIC_SETUP_MODULE_READ", name = "Read Module details")
  @GetMapping("/modules/{id}")
  public CompactRecord.Result readModule(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit,
      @RequestParam(defaultValue = "false") boolean includeDeleted) {
    return RECORDS.get("modules").read(entityManager, id, audit, includeDeleted);
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ACADEMIC_SETUP_UNIT_CREATE', 'PERM_ACADEMIC_SETUP_UNIT_UPDATE',"
          + " 'PERM_ACADEMIC_SETUP_UNIT_DELETE', 'PERM_ACADEMIC_SETUP_UNIT_TYPE_CREATE',"
          + " 'PERM_ACADEMIC_SETUP_UNIT_TYPE_UPDATE')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        "ACADEMIC_SETUP_UNIT_CREATE",
        "ACADEMIC_SETUP_UNIT_UPDATE",
        "ACADEMIC_SETUP_UNIT_DELETE",
        "ACADEMIC_SETUP_UNIT_TYPE_CREATE",
        "ACADEMIC_SETUP_UNIT_TYPE_UPDATE"
      })
  @GetMapping("/{kind:academic-units|academic-unit-types}/{id}")
  public CompactRecord.Result readAcademicUnits(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit,
      @RequestParam(defaultValue = "false") boolean includeDeleted) {
    return RECORDS.get(kind).read(entityManager, id, audit, includeDeleted);
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ACADEMIC_SETUP_YEAR_CLOSE', 'PERM_ACADEMIC_SETUP_YEAR_CREATE',"
          + " 'PERM_ACADEMIC_SETUP_YEAR_OPEN', 'PERM_ACADEMIC_SETUP_YEAR_UPDATE',"
          + " 'PERM_ACADEMIC_SETUP_PERIOD_CLOSE', 'PERM_ACADEMIC_SETUP_PERIOD_CREATE',"
          + " 'PERM_ACADEMIC_SETUP_PERIOD_OPEN', 'PERM_ACADEMIC_SETUP_PERIOD_TYPE_CREATE',"
          + " 'PERM_ACADEMIC_SETUP_PERIOD_TYPE_UPDATE', 'PERM_ACADEMIC_SETUP_PERIOD_UPDATE',"
          + " 'PERM_ACADEMIC_SETUP_INTAKE_CLOSE', 'PERM_ACADEMIC_SETUP_INTAKE_CREATE',"
          + " 'PERM_ACADEMIC_SETUP_INTAKE_OPEN', 'PERM_ACADEMIC_SETUP_INTAKE_UPDATE')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        "ACADEMIC_SETUP_YEAR_CLOSE",
        "ACADEMIC_SETUP_YEAR_CREATE",
        "ACADEMIC_SETUP_YEAR_OPEN",
        "ACADEMIC_SETUP_YEAR_UPDATE",
        "ACADEMIC_SETUP_PERIOD_CLOSE",
        "ACADEMIC_SETUP_PERIOD_CREATE",
        "ACADEMIC_SETUP_PERIOD_OPEN",
        "ACADEMIC_SETUP_PERIOD_TYPE_CREATE",
        "ACADEMIC_SETUP_PERIOD_TYPE_UPDATE",
        "ACADEMIC_SETUP_PERIOD_UPDATE",
        "ACADEMIC_SETUP_INTAKE_CLOSE",
        "ACADEMIC_SETUP_INTAKE_CREATE",
        "ACADEMIC_SETUP_INTAKE_OPEN",
        "ACADEMIC_SETUP_INTAKE_UPDATE"
      })
  @GetMapping("/{kind:academic-years|academic-period-types|academic-periods|intakes}/{id}")
  public CompactRecord.Result readAcademicYears(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ACADEMIC_SETUP_PROGRAMME_ACTIVATE',"
          + " 'PERM_ACADEMIC_SETUP_PROGRAMME_CREATE',"
          + " 'PERM_ACADEMIC_SETUP_PROGRAMME_ENTRY_OPTION_CONFIGURE',"
          + " 'PERM_ACADEMIC_SETUP_PROGRAMME_LEVEL_CREATE',"
          + " 'PERM_ACADEMIC_SETUP_PROGRAMME_LEVEL_UPDATE', 'PERM_ACADEMIC_SETUP_PROGRAMME_READ',"
          + " 'PERM_ACADEMIC_SETUP_PROGRAMME_TYPE_CREATE',"
          + " 'PERM_ACADEMIC_SETUP_PROGRAMME_TYPE_UPDATE', 'PERM_ACADEMIC_SETUP_PROGRAMME_UPDATE',"
          + " 'PERM_ACADEMIC_SETUP_PROGRAMME_VERSION_APPROVE',"
          + " 'PERM_ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE',"
          + " 'PERM_ACADEMIC_SETUP_PROGRAMME_VERSION_RETIRE')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        "ACADEMIC_SETUP_PROGRAMME_ACTIVATE",
        "ACADEMIC_SETUP_PROGRAMME_CREATE",
        "ACADEMIC_SETUP_PROGRAMME_ENTRY_OPTION_CONFIGURE",
        "ACADEMIC_SETUP_PROGRAMME_LEVEL_CREATE",
        "ACADEMIC_SETUP_PROGRAMME_LEVEL_UPDATE",
        "ACADEMIC_SETUP_PROGRAMME_READ",
        "ACADEMIC_SETUP_PROGRAMME_TYPE_CREATE",
        "ACADEMIC_SETUP_PROGRAMME_TYPE_UPDATE",
        "ACADEMIC_SETUP_PROGRAMME_UPDATE",
        "ACADEMIC_SETUP_PROGRAMME_VERSION_APPROVE",
        "ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE",
        "ACADEMIC_SETUP_PROGRAMME_VERSION_RETIRE"
      })
  @GetMapping("/{kind:programme-levels|programme-types|programme-versions}/{id}")
  public CompactRecord.Result readProgrammeLevels(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE',"
          + " 'PERM_ACADEMIC_SETUP_CURRICULUM_MODULE_DELETE',"
          + " 'PERM_ACADEMIC_SETUP_CURRICULUM_MODULE_UPDATE',"
          + " 'PERM_ACADEMIC_SETUP_CURRICULUM_MODULE_USAGE_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        "ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE",
        "ACADEMIC_SETUP_CURRICULUM_MODULE_DELETE",
        "ACADEMIC_SETUP_CURRICULUM_MODULE_UPDATE",
        "ACADEMIC_SETUP_CURRICULUM_MODULE_USAGE_READ"
      })
  @GetMapping("/{kind:curriculum-modules}/{id}")
  public CompactRecord.Result readCurriculumModules(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit,
      @RequestParam(defaultValue = "false") boolean includeDeleted) {
    return RECORDS.get(kind).read(entityManager, id, audit, includeDeleted);
  }

  @PreAuthorize("hasAnyAuthority('PERM_ACADEMIC_REGISTRATION_RULE_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"ACADEMIC_REGISTRATION_RULE_READ"})
  @GetMapping("/{kind:module-requirements|module-offering-policies}/{id}")
  public CompactRecord.Result readModuleRequirements(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }
}
