package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.admissions.*;
import zw.ac.uz.emhare.admissions.api.model.*;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.GradeReferenceOption;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.QualificationReferenceData;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.QualificationReferenceManagementData;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.SubjectReferenceOption;
import zw.ac.uz.emhare.admissions.application.QualificationReferenceDataService;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.PublicEndpoint;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;

/** Qualification subject and grade reference endpoints. @author Tinashe K */
@RestController
@PermissionGroup(
    code = "ADMISSIONS_QUALIFICATION_REFERENCE_DATA",
    name = "Qualification reference data")
@RequestMapping("/api/admissions/qualification-reference-data")
public class QualificationReferenceDataController {

  private final QualificationReferenceDataService referenceDataService;
  private final CoreIdentityClient coreIdentityClient;

  public QualificationReferenceDataController(
      QualificationReferenceDataService referenceDataService,
      CoreIdentityClient coreIdentityClient) {
    this.referenceDataService = referenceDataService;
    this.coreIdentityClient = coreIdentityClient;
  }

  @PublicEndpoint("Public or token-based endpoint; unchanged by ADR-0023.")
  @GetMapping
  public QualificationReferenceData activeReferenceData() {
    return referenceDataService.activeReferenceData();
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @GetMapping("/manage")
  public QualificationReferenceManagementData managementReferenceData() {
    return referenceDataService.managementReferenceData();
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/exam-bodies")
  @ResponseStatus(HttpStatus.CREATED)
  public QualificationReferenceDataService.ExamBodyOption createExamBody(
      @Valid @RequestBody SaveExamBodyRequest request) {
    return referenceDataService.saveExamBody(
        null,
        request.code(),
        request.name(),
        request.countryId(),
        request.active(),
        request.expectedVersion());
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/exam-bodies/{id}")
  public QualificationReferenceDataService.ExamBodyOption updateExamBody(
      @PathVariable("id") UUID id, @Valid @RequestBody SaveExamBodyRequest request) {
    return referenceDataService.saveExamBody(
        id,
        request.code(),
        request.name(),
        request.countryId(),
        request.active(),
        request.expectedVersion());
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/subjects")
  @ResponseStatus(HttpStatus.CREATED)
  public SubjectReferenceOption createSubject(
      @Valid @RequestBody SaveQualificationSubjectReferenceRequest request) {
    return referenceDataService.createSubject(
        request.level(),
        request.code(),
        request.name(),
        request.subjectGroupCode(),
        request.scienceSubject(),
        request.mathematicsSubject(),
        request.englishSubject(),
        request.active());
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/subjects/{subjectId}")
  public SubjectReferenceOption updateSubject(
      @PathVariable("subjectId") UUID subjectId,
      @Valid @RequestBody SaveQualificationSubjectReferenceRequest request) {
    return referenceDataService.updateSubject(
        subjectId,
        request.code(),
        request.name(),
        request.subjectGroupCode(),
        request.scienceSubject(),
        request.mathematicsSubject(),
        request.englishSubject(),
        request.active(),
        request.expectedVersion());
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @DeleteMapping("/subjects/{subjectId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deleteSubject(
      Authentication authentication,
      @PathVariable("subjectId") UUID subjectId,
      @RequestParam(name = "expectedVersion") long expectedVersion) {
    referenceDataService.deleteSubject(subjectId, currentUserId(authentication), expectedVersion);
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/grades")
  @ResponseStatus(HttpStatus.CREATED)
  public GradeReferenceOption createGrade(
      @Valid @RequestBody SaveQualificationGradeReferenceRequest request) {
    return referenceDataService.createGrade(
        request.level(), request.grade(), request.points(), request.pass(), request.sortOrder());
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/grades/{gradeId}")
  public GradeReferenceOption updateGrade(
      @PathVariable("gradeId") UUID gradeId,
      @Valid @RequestBody SaveQualificationGradeReferenceRequest request) {
    return referenceDataService.updateGrade(
        gradeId,
        request.grade(),
        request.points(),
        request.pass(),
        request.sortOrder(),
        request.expectedVersion());
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @DeleteMapping("/grades/{gradeId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deleteGrade(
      Authentication authentication,
      @PathVariable("gradeId") UUID gradeId,
      @RequestParam(name = "expectedVersion") long expectedVersion) {
    referenceDataService.deleteGrade(gradeId, currentUserId(authentication), expectedVersion);
  }

  private UUID currentUserId(Authentication authentication) {
    return coreIdentityClient.syncCurrentUser(authentication).user().id();
  }
}
