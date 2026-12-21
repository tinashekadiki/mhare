package zw.ac.uz.emhare.academicsetup.catalogueimport;

import jakarta.persistence.LockModeType;
import java.util.*;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.AddCurriculumModule;
import zw.ac.uz.emhare.academicsetup.catalogueimport.CatalogueImportService.RowIssue;
import zw.ac.uz.emhare.academicsetup.domain.model.*;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.CatalogueCodeLookup;

/**
 * Snapshot of the drafts, Modules and occupied positions for one catalogue file. @author Tinashe K
 */
final class CurriculumAllocationReview {
  record Allocation(CatalogueRow row, CurriculumModule placement) {}

  private record VersionKey(String programmeCode, String versionCode) {}

  private record ModuleKey(UUID versionId, UUID moduleId) {}

  private record Position(UUID versionId, int sortOrder) {}

  private final CatalogueRowWriter writer;
  private final Map<VersionKey, ProgrammeVersion> versions = new HashMap<>();
  private final Map<String, AcademicModule> modules = new HashMap<>();
  private final Set<ModuleKey> existing = new HashSet<>();
  private final Set<ModuleKey> seen = new HashSet<>();
  private final Set<Position> positions = new HashSet<>();

  CurriculumAllocationReview(
      CatalogueCodeLookup codes,
      CatalogueRowWriter writer,
      List<CatalogueRow> rows,
      boolean applying) {
    this.writer = writer;
    var programmes = new HashSet<String>();
    var moduleCodes = new HashSet<String>();
    for (var row : rows) {
      programmes.add(code(row, "programmeCode"));
      moduleCodes.add(code(row, "moduleCode"));
    }
    // Keep the selected drafts and active Modules stable until the import commits.
    var lock = applying ? LockModeType.PESSIMISTIC_READ : LockModeType.NONE;
    for (var version : codes.draftVersions(programmes, lock)) {
      versions.put(
          new VersionKey(
              version.getProgramme().getCode().toUpperCase(Locale.ROOT),
              version.getVersionCode().toUpperCase(Locale.ROOT)),
          version);
    }
    for (var module : codes.modules(moduleCodes, lock))
      modules.put(module.getCode().toUpperCase(Locale.ROOT), module);
    for (var slot :
        codes.reservedAllocations(
            versions.values().stream().map(ProgrammeVersion::getId).toList())) {
      existing.add(new ModuleKey(slot.versionId(), slot.moduleId()));
      positions.add(new Position(slot.versionId(), slot.sortOrder()));
    }
  }

  private static String code(CatalogueRow row, String field) {
    return row.text(field).toUpperCase(Locale.ROOT);
  }

  List<Allocation> review(
      List<CatalogueRow> rows,
      List<RowIssue> errors,
      List<RowIssue> skipped,
      boolean skipExisting,
      CatalogueProgress progress) {
    List<Allocation> accepted = new ArrayList<>();
    for (var row : rows) {
      var problems = new ArrayList<String>();
      var programmeCode = code(row, "programmeCode");
      var versionCode = code(row, "versionCode");
      var moduleCode = code(row, "moduleCode");
      String label = String.join(" / ", programmeCode, versionCode, moduleCode);
      var version = versions.get(new VersionKey(programmeCode, versionCode));
      var module = modules.get(moduleCode);
      if (version == null)
        problems.add(
            "No draft for programmeCode ("
                + programmeCode
                + ") and versionCode ("
                + versionCode
                + ").");
      if (module == null) problems.add("Unknown moduleCode (" + moduleCode + ").");
      else if (module.getStatus() != AcademicOfferingStatus.ACTIVE)
        problems.add("Use an active Module for moduleCode.");
      if (version != null && module != null) {
        var key = new ModuleKey(version.getId(), module.getId());
        if (!seen.add(key)) problems.add("This is a duplicate allocation in the file.");
        else if (existing.contains(key)) {
          (skipExisting ? skipped : errors)
              .add(
                  new RowIssue(
                      row.number(),
                      label,
                      "Module allocation already exists in this programme version.",
                      true));
          progress.reviewed();
          continue;
        }
      }
      var period =
          writer.validatedField(
              AddCurriculumModule.class,
              "periodNumber",
              () -> row.integer("periodNumber"),
              problems);
      var type =
          writer.validatedField(
              AddCurriculumModule.class,
              "moduleType",
              () -> CatalogueRowWriter.moduleType(row.text("moduleType")),
              problems);
      var credits =
          writer.validatedField(
              AddCurriculumModule.class, "creditValue", () -> row.decimal("creditValue"), problems);
      var mark =
          writer.validatedField(
              AddCurriculumModule.class,
              "minimumMarkRequired",
              () ->
                  row.optional("minimumMarkRequired") == null
                      ? null
                      : row.decimal("minimumMarkRequired"),
              problems);
      var order =
          writer.validatedField(
              AddCurriculumModule.class, "sortOrder", () -> row.integer("sortOrder"), problems);
      if (version != null) {
        if (period != null && period > version.getProgramme().getMaximumDurationPeriods())
          problems.add("periodNumber exceeds the programme maximum duration.");
        if (order != null && !positions.add(new Position(version.getId(), order)))
          problems.add("sortOrder already used in this programme version or file.");
      }
      progress.reviewed();
      if (!problems.isEmpty()) {
        errors.add(new RowIssue(row.number(), label, String.join("; ", problems), false));
        continue;
      }
      accepted.add(
          new Allocation(
              row, new CurriculumModule(version, module, period, type, credits, mark, order)));
    }
    return accepted;
  }
}
