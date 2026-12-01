package zw.ac.uz.emhare.academicsetup.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.CreateModuleOfferingPolicy;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.CreateModuleRequirement;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.ModuleOfferingPolicySummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.ModuleRequirementSummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.VersionedApproval;
import zw.ac.uz.emhare.academicsetup.application.AcademicRegistrationRuleAdministrationService;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;

/** Operator API for governed registration requirements and offerings. @author Tinashe K */
@RestController
@RequestMapping("/api/academic/registration-rules")
@PreAuthorize("@academicSetupRbac.has(authentication, 'ACADEMIC_REGISTRATION_RULE_READ')")
public class AcademicRegistrationRuleController {
  private final AcademicRegistrationRuleAdministrationService service;
  private final EmhareCurrentUserResolver currentUserResolver;

  public AcademicRegistrationRuleController(
      AcademicRegistrationRuleAdministrationService service,
      EmhareCurrentUserResolver currentUserResolver) {
    this.service = service;
    this.currentUserResolver = currentUserResolver;
  }

  @GetMapping("/requirements")
  public List<ModuleRequirementSummary> requirements(@RequestParam UUID programmeVersionId) {
    return service.requirements(programmeVersionId);
  }

  @PostMapping("/requirements")
  @PreAuthorize("@academicSetupRbac.has(authentication, 'ACADEMIC_REGISTRATION_RULE_MANAGE')")
  public ModuleRequirementSummary createRequirement(
      @Valid @RequestBody CreateModuleRequirement command) {
    return service.createRequirement(command);
  }

  @PostMapping("/requirements/{requirementId}/activate")
  @PreAuthorize("@academicSetupRbac.has(authentication, 'ACADEMIC_REGISTRATION_RULE_APPROVE')")
  public ModuleRequirementSummary activateRequirement(
      @PathVariable UUID requirementId,
      @Valid @RequestBody VersionedApproval command,
      Authentication authentication) {
    return service.activateRequirement(
        requirementId, command.expectedVersion(), actorUserId(authentication));
  }

  @GetMapping("/offerings")
  public List<ModuleOfferingPolicySummary> offerings(
      @RequestParam UUID academicPeriodId, @RequestParam UUID programmeVersionId) {
    return service.offerings(academicPeriodId, programmeVersionId);
  }

  @PostMapping("/offerings")
  @PreAuthorize("@academicSetupRbac.has(authentication, 'ACADEMIC_REGISTRATION_RULE_MANAGE')")
  public ModuleOfferingPolicySummary createOffering(
      @Valid @RequestBody CreateModuleOfferingPolicy command) {
    return service.createOffering(command);
  }

  @PostMapping("/offerings/{offeringId}/activate")
  @PreAuthorize("@academicSetupRbac.has(authentication, 'ACADEMIC_REGISTRATION_RULE_APPROVE')")
  public ModuleOfferingPolicySummary activateOffering(
      @PathVariable UUID offeringId,
      @Valid @RequestBody VersionedApproval command,
      Authentication authentication) {
    return service.activateOffering(
        offeringId, command.expectedVersion(), actorUserId(authentication));
  }

  private UUID actorUserId(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(
            () -> new IllegalStateException("Authenticated operator identity is required."))
        .auditUserId();
  }
}
