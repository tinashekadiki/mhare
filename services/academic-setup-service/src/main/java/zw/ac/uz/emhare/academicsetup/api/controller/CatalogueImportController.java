package zw.ac.uz.emhare.academicsetup.api.controller;

import java.io.IOException;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import zw.ac.uz.emhare.academicsetup.catalogueimport.*;
import zw.ac.uz.emhare.academicsetup.catalogueimport.CatalogueImportService.*;
import zw.ac.uz.emhare.common.security.permission.*;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ACADEMIC_SETUP", name = "Academic setup")
@RequestMapping("/api/academic/catalogue-imports")
public class CatalogueImportController {
  private final CatalogueImportService imports;

  private final ProgrammeDurationCorrection corrections;

  public CatalogueImportController(
      CatalogueImportService imports, ProgrammeDurationCorrection corrections) {
    this.corrections = corrections;
    this.imports = imports;
  }

  @GetMapping("/templates")
  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("File layouts for signed-in staff contain no institutional records.")
  public List<CatalogueDataset.Template> templates() {
    return Arrays.stream(CatalogueDataset.values()).map(d -> d.template).toList();
  }

  @PostMapping(value = "/unit-types", consumes = "multipart/form-data")
  @RequiresPermission(
      value = "ACADEMIC_SETUP_UNIT_TYPE_CREATE",
      name = "Create academic unit type",
      risk = PermissionRisk.ELEVATED)
  public Result unitTypes(
      @RequestParam MultipartFile file,
      @RequestParam(defaultValue = "PREVIEW") Mode mode,
      @RequestParam(defaultValue = "") String expectedDigest)
      throws IOException {
    return process(CatalogueDataset.UNIT_TYPES, file, mode, expectedDigest, null);
  }

  @PostMapping(value = "/units", consumes = "multipart/form-data")
  @RequiresPermission(
      value = "ACADEMIC_SETUP_UNIT_CREATE",
      name = "Create academic unit",
      risk = PermissionRisk.ELEVATED)
  public Result units(
      @RequestParam MultipartFile file,
      @RequestParam(defaultValue = "PREVIEW") Mode mode,
      @RequestParam(defaultValue = "") String expectedDigest,
      @RequestParam(required = false) UUID scopeId,
      @RequestParam(defaultValue = "false") boolean rootOnly,
      @RequestParam(defaultValue = "false") boolean skipExistingCodes)
      throws IOException {
    return process(
        CatalogueDataset.UNITS, file, mode, expectedDigest, scopeId, rootOnly, skipExistingCodes);
  }

  @PostMapping(value = "/programme-levels", consumes = "multipart/form-data")
  @RequiresPermission(
      value = "ACADEMIC_SETUP_PROGRAMME_LEVEL_CREATE",
      name = "Create programme level",
      risk = PermissionRisk.ELEVATED)
  public Result programmeLevels(
      @RequestParam MultipartFile file,
      @RequestParam(defaultValue = "PREVIEW") Mode mode,
      @RequestParam(defaultValue = "") String expectedDigest)
      throws IOException {
    return process(CatalogueDataset.PROGRAMME_LEVELS, file, mode, expectedDigest, null);
  }

  @PostMapping(value = "/programme-types", consumes = "multipart/form-data")
  @RequiresPermission(
      value = "ACADEMIC_SETUP_PROGRAMME_TYPE_CREATE",
      name = "Create programme type",
      risk = PermissionRisk.ELEVATED)
  public Result programmeTypes(
      @RequestParam MultipartFile file,
      @RequestParam(defaultValue = "PREVIEW") Mode mode,
      @RequestParam(defaultValue = "") String expectedDigest)
      throws IOException {
    return process(CatalogueDataset.PROGRAMME_TYPES, file, mode, expectedDigest, null);
  }

  @PostMapping(value = "/modules", consumes = "multipart/form-data")
  @RequiresPermission(
      value = "ACADEMIC_SETUP_MODULE_CREATE",
      name = "Create academic module",
      risk = PermissionRisk.ELEVATED)
  public Result modules(
      @RequestParam MultipartFile file,
      @RequestParam(defaultValue = "PREVIEW") Mode mode,
      @RequestParam(defaultValue = "") String expectedDigest,
      @RequestParam(required = false) UUID scopeId,
      @RequestParam(defaultValue = "false") boolean skipExistingCodes)
      throws IOException {
    return process(
        CatalogueDataset.MODULES, file, mode, expectedDigest, scopeId, false, skipExistingCodes);
  }

  @PostMapping(value = "/programmes", consumes = "multipart/form-data")
  @RequiresPermission(
      value = "ACADEMIC_SETUP_PROGRAMME_CREATE",
      name = "Create programme",
      risk = PermissionRisk.ELEVATED)
  public Result programmes(
      @RequestParam MultipartFile file,
      @RequestParam(defaultValue = "PREVIEW") Mode mode,
      @RequestParam(defaultValue = "") String expectedDigest,
      @RequestParam(required = false) UUID scopeId,
      @RequestParam(defaultValue = "false") boolean skipExistingCodes)
      throws IOException {
    return process(
        CatalogueDataset.PROGRAMMES, file, mode, expectedDigest, scopeId, false, skipExistingCodes);
  }

  @PostMapping(value = "/programme-duration-corrections", consumes = "multipart/form-data")
  @RequiresPermission(
      value = "ACADEMIC_SETUP_PROGRAMME_UPDATE",
      name = "Update programme",
      risk = PermissionRisk.ELEVATED)
  public Result correctDurations(
      @RequestParam MultipartFile file,
      @RequestParam(defaultValue = "PREVIEW") Mode mode,
      @RequestParam(defaultValue = "") String expectedDigest)
      throws IOException {
    if (file.getSize() > 512 * 1024)
      throw new IllegalArgumentException("Maximum file size is 512 KiB.");
    return corrections.review(file.getOriginalFilename(), file.getBytes(), mode, expectedDigest);
  }

  @PostMapping(value = "/programme-versions", consumes = "multipart/form-data")
  @RequiresPermission(
      value = "ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE",
      name = "Create programme version",
      risk = PermissionRisk.ELEVATED)
  public Result versions(
      @RequestParam MultipartFile file,
      @RequestParam(defaultValue = "PREVIEW") Mode mode,
      @RequestParam(defaultValue = "") String expectedDigest,
      @RequestParam(required = false) UUID scopeId)
      throws IOException {
    return process(CatalogueDataset.VERSIONS, file, mode, expectedDigest, scopeId);
  }

  @PostMapping(value = "/curriculum-modules", consumes = "multipart/form-data")
  @RequiresPermission(
      value = "ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE",
      name = "Create curriculum module",
      risk = PermissionRisk.ELEVATED)
  public Result placements(
      @RequestParam MultipartFile file,
      @RequestParam(defaultValue = "PREVIEW") Mode mode,
      @RequestParam(defaultValue = "") String expectedDigest,
      @RequestParam(required = false) UUID scopeId,
      @RequestParam(defaultValue = "false") boolean skipExistingCodes)
      throws IOException {
    return process(
        CatalogueDataset.PLACEMENTS, file, mode, expectedDigest, scopeId, false, skipExistingCodes);
  }

  private Result process(
      CatalogueDataset dataset, MultipartFile file, Mode mode, String expectedDigest, UUID scopeId)
      throws IOException {
    return process(dataset, file, mode, expectedDigest, scopeId, false, false);
  }

  private Result process(
      CatalogueDataset dataset,
      MultipartFile file,
      Mode mode,
      String expectedDigest,
      UUID scopeId,
      boolean rootOnly,
      boolean skipExistingCodes)
      throws IOException {
    if (file.getSize() > 512 * 1024)
      throw new IllegalArgumentException("Maximum file size is 512 KiB.");
    return imports.process(
        dataset,
        file.getOriginalFilename(),
        file.getBytes(),
        mode,
        expectedDigest,
        scopeId,
        rootOnly,
        skipExistingCodes);
  }
}
