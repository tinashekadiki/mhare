package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.admissions.application.AdmissionCorrectionHandoffService;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionCorrectionRegister;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;

/**
 * Service-owned duties can be granted separately from access to admissions files. @author Tinashe K
 */
@RestController
@zw.ac.uz.emhare.common.security.permission.PermissionGroup(
    code = "ADMISSIONS_CASEWORK",
    name = "Admissions casework")
@Validated
@RequestMapping("/api/admissions/correction-handoffs")
public class AdmissionCorrectionHandoffController {
  private final AdmissionCorrectionHandoffService service;
  private final CoreIdentityClient core;

  public AdmissionCorrectionHandoffController(
      AdmissionCorrectionHandoffService service, CoreIdentityClient core) {
    this.service = service;
    this.core = core;
  }

  public record Outcome(String state) {}

  public record Decision(
      @NotBlank String action,
      UUID recordId,
      @NotBlank @Size(min = 10, max = 1000) String reason) {}

  @PreAuthorize("hasAuthority('PERM_STUDENT_RECORDS_ADMISSION_CORRECTION_CONFIRM')")
  @DeclaresPermissions("STUDENT_RECORDS_ADMISSION_CORRECTION_CONFIRM")
  @GetMapping("/registry")
  public AdmissionCorrectionRegister.Queue registryQueue(
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return service.pending(true, page, size, parameters);
  }

  @PreAuthorize("hasAuthority('PERM_STUDENT_RECORDS_ADMISSION_CORRECTION_CONFIRM')")
  @DeclaresPermissions("STUDENT_RECORDS_ADMISSION_CORRECTION_CONFIRM")
  @PostMapping("/registry/{id}")
  public Outcome confirmRegistry(
      @PathVariable UUID id, @RequestBody @Valid Decision decision, Authentication auth) {
    return new Outcome(
        service.confirm(
            id,
            true,
            decision.action(),
            decision.recordId(),
            decision.reason(),
            core.syncCurrentUser(auth).user().id()));
  }

  @PreAuthorize("hasAuthority('PERM_FINANCE_ADMISSION_CORRECTION_CONFIRM')")
  @DeclaresPermissions("FINANCE_ADMISSION_CORRECTION_CONFIRM")
  @GetMapping("/finance")
  public AdmissionCorrectionRegister.Queue financeQueue(
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "25") int size,
      @RequestParam Map<String, String> parameters) {
    return service.pending(false, page, size, parameters);
  }

  @PreAuthorize("hasAuthority('PERM_FINANCE_ADMISSION_CORRECTION_CONFIRM')")
  @DeclaresPermissions("FINANCE_ADMISSION_CORRECTION_CONFIRM")
  @PostMapping("/finance/{id}")
  public Outcome confirmFinance(
      @PathVariable UUID id, @RequestBody @Valid Decision decision, Authentication auth) {
    return new Outcome(
        service.confirm(
            id,
            false,
            decision.action(),
            decision.recordId(),
            decision.reason(),
            core.syncCurrentUser(auth).user().id()));
  }
}
