package zw.ac.uz.emhare.academicsetup.application;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The only source of HQL property names and expressions for interactive catalogue reads. Keep
 * output, column predicates and sort expressions together. @author Tinashe K
 */
record AcademicRegister(
    String entity, String defaultOrder, Map<String, String> fields, Set<String> lookupFields) {
  private static final String LEVEL_COUNT =
      "(select count(l) from IntakeProgrammeLevelTarget l where l.intake = e)";
  private static final String SPECIFIC_COUNT =
      "(select count(p) from IntakeProgrammeTarget p where p.intake = e)";

  static AcademicRegister resource(String name) {
    return switch (name) {
      case "academicUnitTypes" ->
          register(
              "AcademicUnitType",
              "e.levelOrder",
              "code name levelOrder leafAllowed status",
              Map.of(),
              "levelOrder leafAllowed");
      case "academicUnits" ->
          register(
              "AcademicUnit",
              "e.name",
              "code name status legacyFacultyCode legacyDepartmentCode",
              Map.of(
                  "academicUnitTypeId",
                  "e.academicUnitType.id",
                  "academicUnitTypeCode",
                  "e.academicUnitType.code",
                  "parentId",
                  "e.parent.id",
                  "parentName",
                  "parentUnit.name",
                  "levelOrder",
                  "e.academicUnitType.levelOrder"),
              "academicUnitTypeId academicUnitTypeCode parentId levelOrder");
      case "academicYears" ->
          register(
              "AcademicYear",
              "e.startDate desc",
              "name startDate endDate status changeReason",
              Map.of("code", "e.name"),
              "startDate endDate");
      case "academicPeriodTypes" ->
          register(
              "AcademicPeriodType",
              "e.sortOrder",
              "code name sortOrder status changeReason",
              Map.of(),
              "sortOrder");
      case "academicPeriods" ->
          register(
              "AcademicPeriod",
              "e.startDate desc",
              "code name startDate endDate status changeReason",
              Map.of(
                  "academicYearId",
                  "e.academicYear.id",
                  "academicYearName",
                  "e.academicYear.name",
                  "academicPeriodTypeId",
                  "e.academicPeriodType.id",
                  "academicPeriodTypeName",
                  "e.academicPeriodType.name"),
              "academicYearId academicYearName academicPeriodTypeId startDate endDate");
      case "intakes" ->
          register(
              "Intake",
              "e.startsOn desc",
              "code name startsOn endsOn offerAcceptanceDeadline registrationDate orientationDate"
                  + " commencementDate status maximumProgrammeChoices changeReason",
              Map.of(
                  "academicYearId",
                  "e.academicYear.id",
                  "academicYearName",
                  "e.academicYear.name",
                  "programmeLevelCount",
                  LEVEL_COUNT,
                  "specificProgrammeCount",
                  SPECIFIC_COUNT),
              "academicYearId academicYearName startsOn endsOn");
      case "programmeLevels" ->
          register(
              "ProgrammeLevel", "e.sortOrder", "code name sortOrder status", Map.of(), "sortOrder");
      case "programmeTypes" ->
          register("ProgrammeType", "e.name", "code name status", Map.of(), "");
      case "programmes" ->
          register(
              "Programme",
              "e.code",
              "code name awardName minimumDurationPeriods maximumDurationPeriods status"
                  + " legacyProgrammeCode changeReason",
              Map.of(
                  "owningAcademicUnitId",
                  "e.owningAcademicUnit.id",
                  "owningAcademicUnitName",
                  "e.owningAcademicUnit.name",
                  "programmeTypeId",
                  "e.programmeType.id",
                  "programmeTypeName",
                  "e.programmeType.name",
                  "programmeLevelId",
                  "e.programmeLevel.id",
                  "programmeLevelName",
                  "e.programmeLevel.name"),
              "programmeLevelId programmeTypeId owningAcademicUnitId");
      case "modules" ->
          register(
              "AcademicModule",
              "e.code",
              "code name description creditValue academicLevel status legacyCourseCode",
              Map.of(
                  "owningAcademicUnitId",
                  "e.owningAcademicUnit.id",
                  "owningAcademicUnitName",
                  "e.owningAcademicUnit.name"),
              "creditValue academicLevel owningAcademicUnitId");
      case "programmeVersions" ->
          register(
              "ProgrammeVersion",
              "e.effectiveFrom desc",
              "versionCode effectiveFrom effectiveTo status approvedByUserId approvedAt",
              Map.of(
                  "programmeId",
                  "e.programme.id",
                  "programmeCode",
                  "e.programme.code",
                  "programmeName",
                  "e.programme.name",
                  "code",
                  "e.versionCode",
                  "name",
                  "e.versionCode",
                  "curriculumModuleCount",
                  "(select count(c) from CurriculumModule c where c.programmeVersion = e)",
                  "totalCredits",
                  "coalesce((select sum(c.creditValue) from CurriculumModule c where"
                      + " c.programmeVersion = e),0)"),
              "programmeId versionCode effectiveFrom effectiveTo");
      case "registrationRequirements" ->
          register(
              "CurriculumModuleRequirement",
              "e.curriculumModule.academicModule.code",
              "requirementType minimumMark status reason createdByUserId approvedByUserId"
                  + " approvedAt",
              Map.of(
                  "curriculumModuleId",
                  "e.curriculumModule.id",
                  "programmeVersionId",
                  "e.curriculumModule.programmeVersion.id",
                  "moduleCode",
                  "e.curriculumModule.academicModule.code",
                  "requiredCurriculumModuleId",
                  "e.requiredCurriculumModule.id",
                  "requiredModuleCode",
                  "e.requiredCurriculumModule.academicModule.code",
                  "code",
                  "e.curriculumModule.academicModule.code",
                  "name",
                  "e.curriculumModule.academicModule.name"),
              "curriculumModuleId");
      case "registrationOfferings" ->
          register(
              "ModuleOfferingPolicy",
              "e.curriculumModule.academicModule.code",
              "capacityLimit timetableSlotsJson status reason createdByUserId approvedByUserId"
                  + " approvedAt",
              Map.of(
                  "curriculumModuleId",
                  "e.curriculumModule.id",
                  "programmeVersionId",
                  "e.curriculumModule.programmeVersion.id",
                  "academicPeriodId",
                  "e.academicPeriod.id",
                  "moduleCode",
                  "e.curriculumModule.academicModule.code",
                  "code",
                  "e.curriculumModule.academicModule.code",
                  "name",
                  "e.curriculumModule.academicModule.name"),
              "curriculumModuleId");
      case "curriculumModules" ->
          register(
              "CurriculumModule",
              "e.periodNumber, e.sortOrder",
              "periodNumber moduleType creditValue minimumMarkRequired sortOrder",
              Map.of(
                  "programmeVersionId",
                  "e.programmeVersion.id",
                  "moduleId",
                  "e.academicModule.id",
                  "moduleCode",
                  "e.academicModule.code",
                  "moduleName",
                  "e.academicModule.name",
                  "code",
                  "e.academicModule.code",
                  "name",
                  "e.academicModule.name"),
              "moduleId creditValue periodNumber");
      default -> throw new IllegalArgumentException("Unknown academic register.");
    };
  }

  private static AcademicRegister register(
      String entity,
      String order,
      String properties,
      Map<String, String> projections,
      String lookup) {
    var fields = new LinkedHashMap<String, String>();
    for (String field : ("id version " + properties).split(" ")) fields.put(field, "e." + field);
    fields.putAll(projections);
    return new AcademicRegister(
        entity, order, fields, Set.of(("id code name status " + lookup).split(" ")));
  }

  List<String> columns(boolean lookup) {
    return fields.keySet().stream()
        .filter(field -> !lookup || lookupFields.contains(field))
        .toList();
  }

  String column(String field) {
    if (entity.equals("Intake") && field.equals("eligibility")) {
      return "concat("
          + LEVEL_COUNT
          + ", ' Programme Levels · ',case when "
          + SPECIFIC_COUNT
          + " = 0 then 'All active Programmes in selected levels' else concat("
          + SPECIFIC_COUNT
          + ",' specific Programmes') end)";
    }
    String path = fields.get(field);
    if (path == null)
      throw new IllegalArgumentException("Unsupported academic register column: " + field);
    return path;
  }

  String filterColumn(String field) {
    // User-visible programme durations are years, while the database stores semesters.
    String path = column(field);
    return field.endsWith("DurationPeriods") ? "(" + path + " / 2.0)" : path;
  }
}
