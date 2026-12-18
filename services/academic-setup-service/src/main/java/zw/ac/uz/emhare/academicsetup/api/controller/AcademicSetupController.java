package zw.ac.uz.emhare.academicsetup.api.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.academicsetup.*;
import zw.ac.uz.emhare.academicsetup.api.model.*;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.AddCurriculumModule;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.ConfigureProgrammeEntryOptions;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateAcademicModule;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateAcademicPeriod;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateAcademicPeriodType;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateAcademicUnit;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateAcademicUnitType;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateAcademicYear;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateIntake;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateProgramme;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateProgrammeLevel;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateProgrammeType;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.CreateProgrammeVersion;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.RemoveCurriculumModule;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.RetireProgrammeVersion;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.UpdateAcademicModule;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.UpdateAcademicPeriod;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.UpdateAcademicPeriodType;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.UpdateAcademicUnit;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.UpdateAcademicUnitType;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.UpdateAcademicYear;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.UpdateCurriculumModule;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.UpdateIntake;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.UpdateProgramme;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.UpdateProgrammeLevel;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.UpdateProgrammeType;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupRequests.VersionedAction;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.AcademicModuleSummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.AcademicPeriodSummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.AcademicPeriodTypeSummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.AcademicSetupOverview;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.AcademicUnitSummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.AcademicUnitTypeSummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.AcademicYearSummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.AdmissionsCatalogue;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.AdmissionsIntakeOption;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.CurriculumModuleSummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.CurriculumModuleUsageSummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.IntakeSummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.ProgrammeHierarchyResolution;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.ProgrammeLevelSummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.ProgrammeSummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.ProgrammeTypeSummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.ProgrammeVersionSummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.RegistrationCatalogue;
import zw.ac.uz.emhare.academicsetup.application.AcademicCatalogueQueryService;
import zw.ac.uz.emhare.academicsetup.application.AcademicSetupService;
import zw.ac.uz.emhare.academicsetup.application.AcademicUnitDeletionService;
import zw.ac.uz.emhare.academicsetup.application.CurriculumModuleAmendmentService;
import zw.ac.uz.emhare.common.persistence.RecordAuditView;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.PublicEndpoint;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ACADEMIC_SETUP", name = "Academic setup")
@RequestMapping("/api/academic")
public class AcademicSetupController {

  private static final String ACADEMIC_SETUP_ADMIN = "hasAnyRole('system-admin', 'academic-admin')";

  private final AcademicSetupService academicSetupService;
  private final CurriculumModuleAmendmentService curriculumModuleAmendmentService;
  private final AcademicCatalogueQueryService academicCatalogueQueryService;
  private final AcademicUnitDeletionService academicUnitDeletionService;

  public AcademicSetupController(
      AcademicSetupService academicSetupService,
      CurriculumModuleAmendmentService curriculumModuleAmendmentService,
      AcademicCatalogueQueryService academicCatalogueQueryService,
      AcademicUnitDeletionService academicUnitDeletionService) {
    this.academicSetupService = academicSetupService;
    this.curriculumModuleAmendmentService = curriculumModuleAmendmentService;
    this.academicCatalogueQueryService = academicCatalogueQueryService;
    this.academicUnitDeletionService = academicUnitDeletionService;
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @GetMapping("/overview")
  public AcademicSetupOverview overview() {
    return academicSetupService.overview();
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @GetMapping("/admissions-catalogue")
  public AdmissionsCatalogue admissionsCatalogue(
      @RequestParam UUID academicYearId, @RequestParam UUID intakeId) {
    return academicSetupService.admissionsCatalogue(academicYearId, intakeId);
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @GetMapping("/admissions-intakes")
  public List<AdmissionsIntakeOption> openAdmissionsIntakes() {
    return academicSetupService.openAdmissionsIntakes();
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @GetMapping("/admissions-intakes/{intakeId}")
  public AdmissionsIntakeOption admissionsIntake(@PathVariable UUID intakeId) {
    return academicSetupService.admissionsIntake(intakeId);
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @GetMapping("/registration-catalogue")
  public RegistrationCatalogue registrationCatalogue(
      @RequestParam UUID academicPeriodId,
      @RequestParam UUID programmeVersionId,
      @RequestParam int periodNumber) {
    return academicSetupService.registrationCatalogue(
        academicPeriodId, programmeVersionId, periodNumber);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_UNIT_TYPE_CREATE",
      name = "Create academic unit type",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/unit-types")
  public ResponseEntity<AcademicUnitTypeSummary> createAcademicUnitType(
      @Valid @RequestBody CreateAcademicUnitType request) {
    AcademicUnitTypeSummary created = academicSetupService.createAcademicUnitType(request);
    return ResponseEntity.created(URI.create("/api/academic/unit-types/" + created.id()))
        .body(created);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_UNIT_TYPE_UPDATE",
      name = "Update academic unit type",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/unit-types/{academicUnitTypeId}")
  public AcademicUnitTypeSummary updateAcademicUnitType(
      @PathVariable("academicUnitTypeId") UUID academicUnitTypeId,
      @Valid @RequestBody UpdateAcademicUnitType request) {
    return academicSetupService.updateAcademicUnitType(academicUnitTypeId, request);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_UNIT_CREATE",
      name = "Create academic unit",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/units")
  public ResponseEntity<AcademicUnitSummary> createAcademicUnit(
      @Valid @RequestBody CreateAcademicUnit request) {
    AcademicUnitSummary created = academicSetupService.createAcademicUnit(request);
    return ResponseEntity.created(URI.create("/api/academic/units/" + created.id())).body(created);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_UNIT_UPDATE",
      name = "Update academic unit",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/units/{academicUnitId}")
  public AcademicUnitSummary updateAcademicUnit(
      @PathVariable UUID academicUnitId, @Valid @RequestBody UpdateAcademicUnit request) {
    return academicSetupService.updateAcademicUnit(academicUnitId, request);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_UNIT_UPDATE",
      name = "Update academic unit",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/units/{academicUnitId}/deleted")
  public AcademicUnitSummary editDeletedAcademicUnit(
      @PathVariable UUID academicUnitId, @Valid @RequestBody UpdateAcademicUnit request) {
    return academicSetupService.editDeletedAcademicUnit(academicUnitId, request);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_UNIT_UPDATE",
      name = "Update academic unit",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/units/{academicUnitId}/restore")
  public ResponseEntity<Void> restoreAcademicUnit(
      @PathVariable UUID academicUnitId, @RequestParam long expectedVersion) {
    academicSetupService.restoreAcademicUnit(academicUnitId, expectedVersion);
    return ResponseEntity.noContent().build();
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_UNIT_DELETE",
      name = "Delete academic unit and its catalogue",
      risk = PermissionRisk.ELEVATED)
  @DeleteMapping("/units/{academicUnitId}/permanent")
  public ResponseEntity<Void> purgeAcademicUnit(
      @PathVariable UUID academicUnitId,
      @RequestParam long expectedVersion,
      @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
    academicUnitDeletionService.purge(academicUnitId, expectedVersion, authorization);
    return ResponseEntity.noContent().build();
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_UNIT_DELETE",
      name = "Delete academic unit and its catalogue",
      risk = PermissionRisk.ELEVATED)
  @GetMapping("/units/{academicUnitId}/deletion-preview")
  public AcademicUnitDeletionService.Impact previewAcademicUnitDeletion(
      @PathVariable UUID academicUnitId) {
    return academicUnitDeletionService.preview(academicUnitId);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_UNIT_DELETE",
      name = "Delete academic unit and its catalogue",
      risk = PermissionRisk.ELEVATED)
  @DeleteMapping("/units/{academicUnitId}")
  public ResponseEntity<Void> deleteAcademicUnit(
      @PathVariable UUID academicUnitId, @RequestParam String expectedRevision) {
    academicUnitDeletionService.delete(academicUnitId, expectedRevision);
    return ResponseEntity.noContent().build();
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ACADEMIC_SETUP_UNIT_CREATE', 'PERM_ACADEMIC_SETUP_UNIT_UPDATE',"
          + " 'PERM_ACADEMIC_SETUP_UNIT_DELETE')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        "ACADEMIC_SETUP_UNIT_CREATE",
        "ACADEMIC_SETUP_UNIT_UPDATE",
        "ACADEMIC_SETUP_UNIT_DELETE"
      })
  @GetMapping("/units")
  public List<AcademicUnitSummary> listAcademicUnits(
      @RequestParam(defaultValue = "false") boolean deletedOnly) {
    return academicCatalogueQueryService.academicUnits(deletedOnly);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_YEAR_CREATE",
      name = "Create academic year",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/years")
  public ResponseEntity<AcademicYearSummary> createAcademicYear(
      @Valid @RequestBody CreateAcademicYear request) {
    AcademicYearSummary created = academicSetupService.createAcademicYear(request);
    return ResponseEntity.created(URI.create("/api/academic/years/" + created.id())).body(created);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_YEAR_UPDATE",
      name = "Update academic year",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/years/{academicYearId}")
  public AcademicYearSummary updateAcademicYear(
      @PathVariable UUID academicYearId, @Valid @RequestBody UpdateAcademicYear request) {
    return academicSetupService.updateAcademicYear(academicYearId, request);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_YEAR_OPEN",
      name = "Open academic year",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/years/{academicYearId}/open")
  public AcademicYearSummary openAcademicYear(
      @PathVariable UUID academicYearId, @Valid @RequestBody VersionedAction request) {
    return academicSetupService.openAcademicYear(academicYearId, request.expectedVersion());
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_YEAR_CLOSE",
      name = "Close academic year",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/years/{academicYearId}/close")
  public AcademicYearSummary closeAcademicYear(
      @PathVariable UUID academicYearId, @Valid @RequestBody VersionedAction request) {
    return academicSetupService.closeAcademicYear(academicYearId, request.expectedVersion());
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_PERIOD_TYPE_CREATE",
      name = "Create academic period type",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/period-types")
  public ResponseEntity<AcademicPeriodTypeSummary> createAcademicPeriodType(
      @Valid @RequestBody CreateAcademicPeriodType request) {
    AcademicPeriodTypeSummary created = academicSetupService.createAcademicPeriodType(request);
    return ResponseEntity.created(URI.create("/api/academic/period-types/" + created.id()))
        .body(created);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_PERIOD_TYPE_UPDATE",
      name = "Update academic period type",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/period-types/{academicPeriodTypeId}")
  public AcademicPeriodTypeSummary updateAcademicPeriodType(
      @PathVariable UUID academicPeriodTypeId,
      @Valid @RequestBody UpdateAcademicPeriodType request) {
    return academicSetupService.updateAcademicPeriodType(academicPeriodTypeId, request);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_PERIOD_CREATE",
      name = "Create academic period",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/periods")
  public ResponseEntity<AcademicPeriodSummary> createAcademicPeriod(
      @Valid @RequestBody CreateAcademicPeriod request) {
    AcademicPeriodSummary created = academicSetupService.createAcademicPeriod(request);
    return ResponseEntity.created(URI.create("/api/academic/periods/" + created.id()))
        .body(created);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_PERIOD_UPDATE",
      name = "Update academic period",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/periods/{academicPeriodId}")
  public AcademicPeriodSummary updateAcademicPeriod(
      @PathVariable UUID academicPeriodId, @Valid @RequestBody UpdateAcademicPeriod request) {
    return academicSetupService.updateAcademicPeriod(academicPeriodId, request);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_PERIOD_OPEN",
      name = "Open academic period",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/periods/{academicPeriodId}/open")
  public AcademicPeriodSummary openAcademicPeriod(
      @PathVariable UUID academicPeriodId, @Valid @RequestBody VersionedAction request) {
    return academicSetupService.openAcademicPeriod(academicPeriodId, request.expectedVersion());
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_PERIOD_CLOSE",
      name = "Close academic period",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/periods/{academicPeriodId}/close")
  public AcademicPeriodSummary closeAcademicPeriod(
      @PathVariable UUID academicPeriodId, @Valid @RequestBody VersionedAction request) {
    return academicSetupService.closeAcademicPeriod(academicPeriodId, request.expectedVersion());
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_INTAKE_CREATE",
      name = "Create intake",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/intakes")
  public ResponseEntity<IntakeSummary> createIntake(@Valid @RequestBody CreateIntake request) {
    IntakeSummary created = academicSetupService.createIntake(request);
    return ResponseEntity.created(URI.create("/api/academic/intakes/" + created.id()))
        .body(created);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_INTAKE_UPDATE",
      name = "Update intake",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/intakes/{intakeId}")
  public IntakeSummary updateIntake(
      @PathVariable UUID intakeId, @Valid @RequestBody UpdateIntake request) {
    return academicSetupService.updateIntake(intakeId, request);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_INTAKE_OPEN",
      name = "Open intake",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/intakes/{intakeId}/open")
  public IntakeSummary openIntake(
      @PathVariable UUID intakeId,
      @Valid @RequestBody VersionedAction request,
      @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
    return academicSetupService.openIntake(intakeId, request.expectedVersion(), authorization);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_INTAKE_CLOSE",
      name = "Close intake",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/intakes/{intakeId}/close")
  public IntakeSummary closeIntake(
      @PathVariable UUID intakeId, @Valid @RequestBody VersionedAction request) {
    return academicSetupService.closeIntake(intakeId, request.expectedVersion());
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_PROGRAMME_LEVEL_CREATE",
      name = "Create programme level",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/programme-levels")
  public ResponseEntity<ProgrammeLevelSummary> createProgrammeLevel(
      @Valid @RequestBody CreateProgrammeLevel request) {
    ProgrammeLevelSummary created = academicSetupService.createProgrammeLevel(request);
    return ResponseEntity.created(URI.create("/api/academic/programme-levels/" + created.id()))
        .body(created);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_PROGRAMME_LEVEL_UPDATE",
      name = "Update programme level",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/programme-levels/{programmeLevelId}")
  public ProgrammeLevelSummary updateProgrammeLevel(
      @PathVariable UUID programmeLevelId, @Valid @RequestBody UpdateProgrammeLevel request) {
    return academicSetupService.updateProgrammeLevel(programmeLevelId, request);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_PROGRAMME_TYPE_CREATE",
      name = "Create programme type",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/programme-types")
  public ResponseEntity<ProgrammeTypeSummary> createProgrammeType(
      @Valid @RequestBody CreateProgrammeType request) {
    ProgrammeTypeSummary created = academicSetupService.createProgrammeType(request);
    return ResponseEntity.created(URI.create("/api/academic/programme-types/" + created.id()))
        .body(created);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_PROGRAMME_TYPE_UPDATE",
      name = "Update programme type",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/programme-types/{programmeTypeId}")
  public ProgrammeTypeSummary updateProgrammeType(
      @PathVariable UUID programmeTypeId, @Valid @RequestBody UpdateProgrammeType request) {
    return academicSetupService.updateProgrammeType(programmeTypeId, request);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_PROGRAMME_CREATE",
      name = "Create programme",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/programmes")
  public ResponseEntity<ProgrammeSummary> createProgramme(
      @Valid @RequestBody CreateProgramme request) {
    ProgrammeSummary created = academicSetupService.createProgramme(request);
    return ResponseEntity.created(URI.create("/api/academic/programmes/" + created.id()))
        .body(created);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_PROGRAMME_UPDATE",
      name = "Update programme",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/programmes/{programmeId}")
  public ProgrammeSummary updateProgramme(
      @PathVariable UUID programmeId, @Valid @RequestBody UpdateProgramme request) {
    return academicSetupService.updateProgramme(programmeId, request);
  }

  @RequiresPermission(value = "ACADEMIC_SETUP_PROGRAMME_READ", name = "Read programme details")
  @GetMapping("/programmes/{programmeId}")
  public ProgrammeSummary programmeDetail(@PathVariable UUID programmeId) {
    return academicSetupService.programmeDetail(programmeId);
  }

  @RequiresPermission(value = "ACADEMIC_SETUP_PROGRAMME_READ", name = "Read programme details")
  @GetMapping("/programmes/deleted")
  public List<ProgrammeSummary> deletedProgrammes() {
    return academicCatalogueQueryService.deletedProgrammes();
  }

  @RequiresPermission(value = "ACADEMIC_SETUP_PROGRAMME_READ", name = "Read programme details")
  @GetMapping("/programmes/{programmeId}/audit")
  public RecordAuditView programmeAudit(@PathVariable UUID programmeId) {
    return academicSetupService.programmeAudit(programmeId);
  }

  @RequiresPermission(value = "ACADEMIC_SETUP_MODULE_READ", name = "Read Module details")
  @GetMapping("/modules/{moduleId}")
  public AcademicModuleSummary moduleDetail(@PathVariable UUID moduleId) {
    return academicSetupService.moduleDetail(moduleId);
  }

  @RequiresPermission(value = "ACADEMIC_SETUP_MODULE_READ", name = "Read Module details")
  @GetMapping("/modules/deleted")
  public List<AcademicModuleSummary> deletedModules() {
    return academicCatalogueQueryService.deletedModules();
  }

  @RequiresPermission(value = "ACADEMIC_SETUP_MODULE_READ", name = "Read Module details")
  @GetMapping("/modules/{moduleId}/audit")
  public RecordAuditView moduleAudit(@PathVariable UUID moduleId) {
    return academicSetupService.moduleAudit(moduleId);
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @GetMapping("/programmes/{programmeId}/hierarchy")
  public ProgrammeHierarchyResolution programmeHierarchy(
      @PathVariable("programmeId") UUID programmeId) {
    return academicSetupService.resolveProgrammeHierarchy(programmeId);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_PROGRAMME_ACTIVATE",
      name = "Activate programme",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/programmes/{programmeId}/activate")
  public ProgrammeSummary activateProgramme(
      @PathVariable UUID programmeId, @Valid @RequestBody VersionedAction request) {
    return academicSetupService.activateProgramme(programmeId, request.expectedVersion());
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @GetMapping("/programmes/{programmeId}/versions")
  public List<ProgrammeVersionSummary> programmeVersions(@PathVariable UUID programmeId) {
    return academicSetupService.programmeVersions(programmeId);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE",
      name = "Create programme version",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/programmes/{programmeId}/versions")
  public ResponseEntity<ProgrammeVersionSummary> createProgrammeVersion(
      @PathVariable UUID programmeId, @Valid @RequestBody CreateProgrammeVersion request) {
    ProgrammeVersionSummary created =
        academicSetupService.createProgrammeVersion(programmeId, request);
    return ResponseEntity.created(URI.create("/api/academic/programme-versions/" + created.id()))
        .body(created);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_PROGRAMME_ENTRY_OPTION_CONFIGURE",
      name = "Configure programme entry option",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/programme-versions/{programmeVersionId}/entry-options")
  public ProgrammeVersionSummary configureProgrammeEntryOptions(
      @PathVariable("programmeVersionId") UUID programmeVersionId,
      @Valid @RequestBody ConfigureProgrammeEntryOptions request) {
    return academicSetupService.configureProgrammeEntryOptions(programmeVersionId, request);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_MODULE_CREATE",
      name = "Create academic module",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/modules")
  public ResponseEntity<AcademicModuleSummary> createAcademicModule(
      @Valid @RequestBody CreateAcademicModule request) {
    AcademicModuleSummary created = academicSetupService.createAcademicModule(request);
    return ResponseEntity.created(URI.create("/api/academic/modules/" + created.id()))
        .body(created);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_MODULE_UPDATE",
      name = "Update academic module",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/modules/{moduleId}")
  public AcademicModuleSummary updateAcademicModule(
      @PathVariable UUID moduleId, @Valid @RequestBody UpdateAcademicModule request) {
    return academicSetupService.updateAcademicModule(moduleId, request);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_MODULE_ACTIVATE",
      name = "Activate academic module",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/modules/{moduleId}/activate")
  public AcademicModuleSummary activateAcademicModule(
      @PathVariable UUID moduleId, @Valid @RequestBody VersionedAction request) {
    return academicSetupService.activateAcademicModule(moduleId, request.expectedVersion());
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Readable by any signed-in user; unchanged by ADR-0023.")
  @GetMapping("/programme-versions/{programmeVersionId}/curriculum")
  public List<CurriculumModuleSummary> curriculum(@PathVariable UUID programmeVersionId) {
    return academicSetupService.curriculum(programmeVersionId);
  }

  @PreAuthorize(
      "hasAnyAuthority('PERM_ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE',"
          + " 'PERM_ACADEMIC_SETUP_CURRICULUM_MODULE_UPDATE',"
          + " 'PERM_ACADEMIC_SETUP_CURRICULUM_MODULE_DELETE',"
          + " 'PERM_ACADEMIC_SETUP_CURRICULUM_MODULE_USAGE_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {
        "ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE",
        "ACADEMIC_SETUP_CURRICULUM_MODULE_UPDATE",
        "ACADEMIC_SETUP_CURRICULUM_MODULE_DELETE",
        "ACADEMIC_SETUP_CURRICULUM_MODULE_USAGE_READ"
      })
  @GetMapping("/programme-versions/{programmeVersionId}/curriculum/deleted")
  public List<CurriculumModuleSummary> deletedCurriculumModules(
      @PathVariable UUID programmeVersionId) {
    return academicCatalogueQueryService.deletedCurriculumModules(programmeVersionId);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE",
      name = "Create curriculum module",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/programme-versions/{programmeVersionId}/curriculum")
  public ResponseEntity<CurriculumModuleSummary> addCurriculumModule(
      @PathVariable UUID programmeVersionId, @Valid @RequestBody AddCurriculumModule request) {
    CurriculumModuleSummary created =
        academicSetupService.addCurriculumModule(programmeVersionId, request);
    return ResponseEntity.created(
            URI.create(
                "/api/academic/programme-versions/"
                    + programmeVersionId
                    + "/curriculum/"
                    + created.id()))
        .body(created);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_CURRICULUM_MODULE_UPDATE",
      name = "Update curriculum module",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/programme-versions/{programmeVersionId}/curriculum/{curriculumModuleId}")
  public CurriculumModuleSummary updateCurriculumModule(
      @PathVariable("programmeVersionId") UUID programmeVersionId,
      @PathVariable("curriculumModuleId") UUID curriculumModuleId,
      @Valid @RequestBody UpdateCurriculumModule request) {
    return academicSetupService.updateCurriculumModule(
        programmeVersionId, curriculumModuleId, request);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_CURRICULUM_MODULE_USAGE_READ",
      name = "View curriculum module usage")
  @GetMapping("/programme-versions/{programmeVersionId}/curriculum/{curriculumModuleId}/usage")
  public CurriculumModuleUsageSummary curriculumModuleUsage(
      @PathVariable("programmeVersionId") UUID programmeVersionId,
      @PathVariable("curriculumModuleId") UUID curriculumModuleId) {
    return curriculumModuleAmendmentService.usage(programmeVersionId, curriculumModuleId);
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_CURRICULUM_MODULE_DELETE",
      name = "Delete curriculum module",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/programme-versions/{programmeVersionId}/curriculum/{curriculumModuleId}/removal")
  public ResponseEntity<Void> removeCurriculumModule(
      @PathVariable("programmeVersionId") UUID programmeVersionId,
      @PathVariable("curriculumModuleId") UUID curriculumModuleId,
      @Valid @RequestBody RemoveCurriculumModule request) {
    curriculumModuleAmendmentService.remove(programmeVersionId, curriculumModuleId, request);
    return ResponseEntity.noContent().build();
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_PROGRAMME_VERSION_APPROVE",
      name = "Approve programme version",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/programme-versions/{programmeVersionId}/approve")
  public ProgrammeVersionSummary approveProgrammeVersion(
      @PathVariable UUID programmeVersionId, @Valid @RequestBody VersionedAction request) {
    return academicSetupService.approveProgrammeVersion(
        programmeVersionId, request.expectedVersion());
  }

  @RequiresPermission(
      value = "ACADEMIC_SETUP_PROGRAMME_VERSION_RETIRE",
      name = "Retire programme version",
      risk = PermissionRisk.CRITICAL)
  @PostMapping("/programme-versions/{programmeVersionId}/retire")
  public ProgrammeVersionSummary retireProgrammeVersion(
      @PathVariable UUID programmeVersionId, @Valid @RequestBody RetireProgrammeVersion request) {
    return academicSetupService.retireProgrammeVersion(
        programmeVersionId, request.expectedVersion(), request.retirementDate());
  }
}
