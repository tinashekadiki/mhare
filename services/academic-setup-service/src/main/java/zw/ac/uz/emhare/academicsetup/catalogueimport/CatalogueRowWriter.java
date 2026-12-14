package zw.ac.uz.emhare.academicsetup.catalogueimport;

import jakarta.validation.Validator;
import java.util.UUID;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.*;
import zw.ac.uz.emhare.academicsetup.application.AcademicSetupService;
import zw.ac.uz.emhare.academicsetup.domain.model.*;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.CatalogueCodeLookup;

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
      case MODULES ->
          setup.createAcademicModule(
              checked(
                  new CreateAcademicModule(
                      withinScope(
                          scopeId,
                          codes.byCode(AcademicUnit.class, row.text("ownerCode")),
                          "ownerCode"),
                      code,
                      name,
                      row.text("description"),
                      row.decimal("creditValue"),
                      row.integer("academicLevel"),
                      row.optional("legacyCourseCode"))));
      case PROGRAMMES ->
          setup.createProgramme(
              checked(
                  new CreateProgramme(
                      withinScope(
                          scopeId,
                          codes.byCode(AcademicUnit.class, row.text("ownerCode")),
                          "ownerCode"),
                      codes.byCode(ProgrammeType.class, row.text("typeCode")),
                      codes.byCode(ProgrammeLevel.class, row.text("levelCode")),
                      code,
                      name,
                      row.text("awardName"),
                      row.integer("minimumDurationPeriods"),
                      row.integer("maximumDurationPeriods"),
                      row.optional("legacyProgrammeCode"))));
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

  private CurriculumModuleType moduleType(String value) {
    try {
      return CurriculumModuleType.valueOf(value.toUpperCase(java.util.Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("moduleType must be COMPULSORY, ELECTIVE or OPTIONAL.");
    }
  }
}
