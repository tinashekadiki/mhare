package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.admissions.application.AdmissionDecisionCorrectionService;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.common.security.permission.*;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/admissions/applications/{applicationId}/decision-corrections")
@PermissionGroup(code = "ADMISSIONS_CASEWORK", name = "Admissions casework")
public class AdmissionDecisionCorrectionController {
  private final AdmissionDecisionCorrectionService service;
  private final CoreIdentityClient core;

  public AdmissionDecisionCorrectionController(
      AdmissionDecisionCorrectionService service, CoreIdentityClient core) {
    this.service = service;
    this.core = core;
  }

  public record Request(
      @NotNull UUID requestId, @NotBlank @Size(min = 10, max = 1000) String evidence) {}

  public record Decision(
      @NotNull Boolean approve, @NotBlank @Size(min = 10, max = 1000) String reason) {}

  @GetMapping
  @PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_DECISION_CORRECTION_REQUEST','PERM_ADMISSIONS_DECISION_CORRECTION_APPROVE')")
  @DeclaresPermissions({
    "ADMISSIONS_DECISION_CORRECTION_REQUEST",
    "ADMISSIONS_DECISION_CORRECTION_APPROVE"
  })
  public AdmissionDecisionCorrectionService.History list(
      @PathVariable UUID applicationId,
      Authentication auth,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return service.list(applicationId, core.syncCurrentUser(auth), page, size, parameters);
  }

  @PostMapping
  @RequiresPermission(
      value = "ADMISSIONS_DECISION_CORRECTION_REQUEST",
      name = "Request an admissions decision correction",
      risk = PermissionRisk.ELEVATED)
  public AdmissionDecisionCorrectionService.View request(
      @PathVariable UUID applicationId, Authentication auth, @Valid @RequestBody Request request) {
    return service.request(
        applicationId, request.requestId(), request.evidence(), core.syncCurrentUser(auth));
  }

  @PostMapping("/{id}/decision")
  @RequiresPermission(
      value = "ADMISSIONS_DECISION_CORRECTION_APPROVE",
      name = "Decide admissions corrections",
      risk = PermissionRisk.CRITICAL)
  public AdmissionDecisionCorrectionService.View decide(
      @PathVariable UUID applicationId,
      @PathVariable UUID id,
      Authentication auth,
      @Valid @RequestBody Decision decision) {
    return service.decide(
        applicationId, id, decision.approve(), decision.reason(), core.syncCurrentUser(auth));
  }
}
