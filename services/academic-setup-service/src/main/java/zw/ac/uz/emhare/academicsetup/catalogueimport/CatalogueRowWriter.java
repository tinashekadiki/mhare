package zw.ac.uz.emhare.academicsetup.catalogueimport;

import jakarta.validation.Validator;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.*;
import zw.ac.uz.emhare.academicsetup.application.AcademicSetupService;
import zw.ac.uz.emhare.academicsetup.domain.model.*;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.CatalogueCodeLookup;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.CatalogueCodeLookup.Register;

/**
 * Uses the same validation and service operations as the individual Academic Setup forms. @author
 * Tinashe K
 */
@Component
class CatalogueRowWriter {
  private final AcademicSetupService setup;
  private final CatalogueCodeLookup codes;
  private final Validator validator;

  CatalogueRowWriter(AcademicSetupService setup, CatalogueCodeLookup codes, Validator validator) {
    this.setup = setup;
    this.codes = codes;
    this.validator = validator;
  }

  private <T> T checked(T command) {
    var violations = validator.validate(command);
    if (!violations.isEmpty())
      throw new IllegalArgumentException(
          violations.stream()
              .map(v -> v.getPropertyPath() + " " + v.getMessage())
              .sorted()
              .collect(java.util.stream.Collectors.joining(", ")));
    return command;
  }

  Set<String> existingCodes(CatalogueDataset dataset, Set<String> candidates) {
    Register register =
        switch (dataset) {
          case UNITS -> Register.UNITS;
          case PROGRAMMES -> Register.PROGRAMMES;
          case MODULES -> Register.MODULES;
          default ->
              throw new IllegalArgumentException(
                  "This dataset does not support code-based imports.");
        };
    return codes.existingCodes(register, candidates);
  }

  // Resolve both references independently so one bad field does not hide another.
  void createHierarchyUnit(CatalogueRow row) {
    var problems = new ArrayList<String>();
    UUID type = resolve(AcademicUnitType.class, row, "unitTypeCode", problems);
    UUID parent =
        row.optional("parentCode") == null
            ? null
            : resolve(AcademicUnit.class, row, "parentCode", problems);
    var command =
        new CreateAcademicUnit(
            type,
            parent,
            row.text("code"),
            row.text("name"),
            row.optional("legacyFacultyCode"),
            row.optional("legacyDepartmentCode"));
    validator.validate(command).stream()
        .filter(v -> !v.getPropertyPath().toString().equals("academicUnitTypeId"))
        .map(v -> v.getPropertyPath() + " " + v.getMessage())
        .sorted()
        .forEach(problems::add);
    if (!problems.isEmpty()) throw new IllegalArgumentException(String.join("; ", problems));
    setup.createAcademicUnit(command);
  }

  private UUID resolve(Class<?> entity, CatalogueRow row, String field, List<String> problems) {
    String code = row.text(field);
    return codes
        .findId(entity, code)
        .orElseGet(
            () -> {
              problems.add("Unknown " + field + " (" + code + ")");
              return null;
            });
  }

  <T> T validatedField(Class<?> request, String field, Supplier<T> read, List<String> problems) {
    T value;
    try {
      value = read.get();
    } catch (IllegalArgumentException invalid) {
      problems.add(invalid.getMessage());
      return null;
    }
    validator.validateValue(request, field, value).stream()
        .map(v -> field + " " + v.getMessage())
        .sorted()
        .forEach(problems::add);
    return value;
  }

  private void createModule(CatalogueRow row, UUID scopeId) {
    var problems = new ArrayList<String>();
    UUID owner = resolve(AcademicUnit.class, row, "ownerCode", problems);
    var code = validatedField(CreateAcademicModule.class, "code", () -> row.text("code"), problems);
    var name = validatedField(CreateAcademicModule.class, "name", () -> row.text("name"), problems);
    var description =
        validatedField(
            CreateAcademicModule.class, "description", () -> row.text("description"), problems);
    var credits =
        validatedField(
            CreateAcademicModule.class, "creditValue", () -> row.decimal("creditValue"), problems);
    var level =
        validatedField(
            CreateAcademicModule.class,
            "academicLevel",
            () -> row.integer("academicLevel"),
            problems);
    var legacyCode =
        validatedField(
            CreateAcademicModule.class,
            "legacyCourseCode",
            () -> row.optional("legacyCourseCode"),
            problems);
    if (!problems.isEmpty()) throw new IllegalArgumentException(String.join("; ", problems));
    setup.createAcademicModule(
        checked(
            new CreateAcademicModule(
                withinScope(scopeId, owner, "ownerCode"),
                code,
                name,
                description,
                credits,
                level,
                legacyCode)));
  }

  void create(CatalogueDataset dataset, CatalogueRow row, UUID scopeId) {
    String code = row.text("code"), name = row.text("name");
    switch (dataset) {
      case UNIT_TYPES ->
          setup.createAcademicUnitType(
              checked(
                  new CreateAcademicUnitType(
                      code, name, row.integer("levelOrder"), row.flag("leafAllowed"))));
      case UNITS ->
          setup.createAcademicUnit(
              checked(
                  new CreateAcademicUnit(
                      codes.byCode(AcademicUnitType.class, row.text("unitTypeCode")),
                      withinScope(
                          scopeId,
                          row.optional("parentCode") == null
                              ? null
                              : codes.byCode(AcademicUnit.class, row.text("parentCode")),
                          "parentCode"),
                      code,
                      name,
                      row.optional("legacyFacultyCode"),
                      row.optional("legacyDepartmentCode"))));
      case PROGRAMME_LEVELS ->
          setup.createProgrammeLevel(
              checked(new CreateProgrammeLevel(code, name, row.integer("sortOrder"))));
      case PROGRAMME_TYPES ->
          setup.createProgrammeType(checked(new CreateProgrammeType(code, name)));
      case MODULES -> createModule(row, scopeId);
      case PROGRAMMES -> {
        var problems = new ArrayList<String>();
        UUID owner = resolve(AcademicUnit.class, row, "ownerCode", problems);
        UUID type = resolve(ProgrammeType.class, row, "typeCode", problems);
        UUID level = resolve(ProgrammeLevel.class, row, "levelCode", problems);
        int minimum = row.durationPeriods("minimumDurationYears", problems);
        int maximum = row.durationPeriods("maximumDurationYears", problems);
        if (maximum > 0 && maximum < minimum)
          problems.add("maximumDurationYears cannot be shorter than minimumDurationYears.");
        if (!problems.isEmpty()) throw new IllegalArgumentException(String.join("; ", problems));
        setup.importProgramme(
            checked(
                new CreateProgramme(
                    withinScope(scopeId, owner, "ownerCode"),
                    type,
                    level,
                    code,
                    name,
                    row.text("awardName"),
                    minimum,
                    maximum,
                    row.optional("legacyProgrammeCode"))));
      }
      case VERSIONS ->
          setup.createProgrammeVersion(
              withinScope(
                  scopeId,
                  codes.byCode(Programme.class, row.text("programmeCode")),
                  "programmeCode"),
              checked(
                  new CreateProgrammeVersion(
                      row.text("versionCode"),
                      row.date("effectiveFrom"),
                      row.optional("effectiveTo") == null ? null : row.date("effectiveTo"))));
      case PLACEMENTS ->
          setup.addCurriculumModule(
              withinScope(
                  scopeId,
                  codes.draftVersion(row.text("programmeCode"), row.text("versionCode")),
                  "programmeCode and versionCode"),
              checked(
                  new AddCurriculumModule(
                      codes.byCode(AcademicModule.class, row.text("moduleCode")),
                      row.integer("periodNumber"),
                      moduleType(row.text("moduleType")),
                      row.decimal("creditValue"),
                      row.optional("minimumMarkRequired") == null
                          ? null
                          : row.decimal("minimumMarkRequired"),
                      row.integer("sortOrder"),
                      "Imported from the academic catalogue file.")));
    }
  }

  private UUID withinScope(UUID selectedId, UUID rowId, String columns) {
    if (selectedId != null && !selectedId.equals(rowId)) {
      throw new IllegalArgumentException(columns + " must match the selected import target.");
    }
    return rowId;
  }

  List<CurriculumAllocationReview.Allocation> reviewAllocations(
      List<CatalogueRow> rows,
      List<CatalogueImportService.RowIssue> errors,
      List<CatalogueImportService.RowIssue> skipped,
      boolean skipExisting,
      boolean applying,
      CatalogueProgress progress) {
    return new CurriculumAllocationReview(codes, this, rows, applying)
        .review(rows, errors, skipped, skipExisting, progress);
  }

  void allocate(List<CurriculumAllocationReview.Allocation> allocations) {
    setup.addReviewedCurriculumModules(
        allocations.stream().map(CurriculumAllocationReview.Allocation::placement).toList());
  }

  static CurriculumModuleType moduleType(String value) {
    try {
      return CurriculumModuleType.valueOf(value.toUpperCase(java.util.Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("moduleType must be COMPULSORY, ELECTIVE or OPTIONAL.");
    }
  }
}
