package zw.ac.uz.emhare.academicsetup.api.controller;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import zw.ac.uz.emhare.academicsetup.catalogueimport.CatalogueImportJobs;
import zw.ac.uz.emhare.academicsetup.catalogueimport.CatalogueImportJobs.Job;
import zw.ac.uz.emhare.academicsetup.catalogueimport.CatalogueImportJobs.Page;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.EmharePermissionAuthorities;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;

/**
 * Queues imports and pages the caller's results. The job service checks ownership and the exact
 * dataset permission whenever a job ID is used.
 *
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ACADEMIC_SETUP", name = "Academic setup")
@RequestMapping("/api/academic/catalogue-imports/jobs")
public class CatalogueImportJobController {
  private static final String UNIT_TYPES = "ACADEMIC_SETUP_UNIT_TYPE_CREATE";
  private static final String UNITS = "ACADEMIC_SETUP_UNIT_CREATE";
  private static final String LEVELS = "ACADEMIC_SETUP_PROGRAMME_LEVEL_CREATE";
  private static final String TYPES = "ACADEMIC_SETUP_PROGRAMME_TYPE_CREATE";
  private static final String MODULES = "ACADEMIC_SETUP_MODULE_CREATE";
  private static final String PROGRAMMES = "ACADEMIC_SETUP_PROGRAMME_CREATE";
  private static final String VERSIONS = "ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE";
  private static final String ALLOCATIONS = "ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE";
  private static final String CORRECTIONS = "ACADEMIC_SETUP_PROGRAMME_UPDATE";
  private static final String CAN_IMPORT =
      "hasAnyAuthority('PERM_"
          + UNIT_TYPES
          + "','PERM_"
          + UNITS
          + "','PERM_"
          + LEVELS
          + "','PERM_"
          + TYPES
          + "','PERM_"
          + MODULES
          + "','PERM_"
          + PROGRAMMES
          + "','PERM_"
          + VERSIONS
          + "','PERM_"
          + ALLOCATIONS
          + "','PERM_"
          + CORRECTIONS
          + "')";
  private static final Pattern FILE_NAME =
      Pattern.compile("(?i)[^/\\\\\\p{Cntrl}]{1,250}\\.(csv|xlsx)");
  private final CatalogueImportJobs jobs;

  public CatalogueImportJobController(CatalogueImportJobs jobs) {
    this.jobs = jobs;
  }

  @PostMapping(value = "/{dataset}", consumes = "multipart/form-data")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @PreAuthorize(CAN_IMPORT)
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        UNIT_TYPES,
        UNITS,
        LEVELS,
        TYPES,
        MODULES,
        PROGRAMMES,
        VERSIONS,
        ALLOCATIONS,
        CORRECTIONS
      })
  public Job preview(
      Authentication auth,
      @PathVariable String dataset,
      @RequestParam MultipartFile file,
      @RequestParam(required = false) UUID scopeId,
      @RequestParam(required = false) UUID programmeId,
      @RequestParam(defaultValue = "false") boolean rootOnly,
      @RequestParam(defaultValue = "false") boolean skipExistingCodes)
      throws IOException {
    String authority =
        EmharePermissionAuthorities.authority(CatalogueImportJobs.permission(dataset));
    if (auth.getAuthorities().stream().noneMatch(grant -> authority.equals(grant.getAuthority()))) {
      throw new AccessDeniedException("Dataset import permission required.");
    }
    if (file.isEmpty()) throw new IllegalArgumentException("Choose a non-empty import file.");
    if (file.getSize() > 512 * 1024)
      throw new IllegalArgumentException("Maximum file size is 512 KiB.");
    String filename = Objects.toString(file.getOriginalFilename(), "").strip();
    if (!FILE_NAME.matcher(filename).matches())
      throw new IllegalArgumentException("Choose a UTF-8 CSV or XLSX file with a valid filename.");
    return jobs.preview(
        auth,
        dataset,
        filename,
        file.getBytes(),
        scopeId,
        programmeId,
        rootOnly,
        skipExistingCodes);
  }

  @PostMapping("/{id}/skip")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @PreAuthorize(CAN_IMPORT)
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        UNIT_TYPES,
        UNITS,
        LEVELS,
        TYPES,
        MODULES,
        PROGRAMMES,
        VERSIONS,
        ALLOCATIONS,
        CORRECTIONS
      })
  public Job skip(Authentication auth, @PathVariable UUID id) {
    return jobs.skip(auth, id);
  }

  @PostMapping("/{id}/apply")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @PreAuthorize(CAN_IMPORT)
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        UNIT_TYPES,
        UNITS,
        LEVELS,
        TYPES,
        MODULES,
        PROGRAMMES,
        VERSIONS,
        ALLOCATIONS,
        CORRECTIONS
      })
  public Job apply(
      Authentication auth, @PathVariable UUID id, @RequestParam String expectedDigest) {
    return jobs.apply(auth, id, expectedDigest);
  }

  @GetMapping("/{id}")
  @PreAuthorize(CAN_IMPORT)
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        UNIT_TYPES,
        UNITS,
        LEVELS,
        TYPES,
        MODULES,
        PROGRAMMES,
        VERSIONS,
        ALLOCATIONS,
        CORRECTIONS
      })
  public Job status(Authentication auth, @PathVariable UUID id) {
    return jobs.status(auth, id);
  }

  @GetMapping("/{id}/rows")
  @PreAuthorize(CAN_IMPORT)
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        UNIT_TYPES,
        UNITS,
        LEVELS,
        TYPES,
        MODULES,
        PROGRAMMES,
        VERSIONS,
        ALLOCATIONS,
        CORRECTIONS
      })
  public Page rows(
      Authentication auth,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "sample") String section,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> params) {
    return jobs.rows(auth, id, section, page, size, params);
  }

  @GetMapping
  @PreAuthorize(CAN_IMPORT)
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        UNIT_TYPES,
        UNITS,
        LEVELS,
        TYPES,
        MODULES,
        PROGRAMMES,
        VERSIONS,
        ALLOCATIONS,
        CORRECTIONS
      })
  public Page list(
      Authentication auth,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "10") int size,
      @RequestParam(defaultValue = "") String search) {
    return jobs.list(auth, page, size, search);
  }
}
