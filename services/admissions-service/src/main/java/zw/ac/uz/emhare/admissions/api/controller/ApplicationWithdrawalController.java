package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.admissions.application.ApplicationWithdrawalService;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.common.security.permission.*;

/** Application withdrawal before conversion to a student record. @author Tinashe K */
@RestController
@RequestMapping("/api/admissions/applications/{applicationId}/withdrawal")
@PermissionGroup(code = "ADMISSIONS_CASEWORK", name = "Admissions casework")
public class ApplicationWithdrawalController {
  private final ApplicationWithdrawalService withdrawal;
  private final CoreIdentityClient core;

  public ApplicationWithdrawalController(
      ApplicationWithdrawalService withdrawal, CoreIdentityClient core) {
    this.withdrawal = withdrawal;
    this.core = core;
  }

  public record WithdrawalReason(@NotBlank @Size(min = 10, max = 1000) String reason) {}

  @SelfServiceEndpoint
  @PostMapping("/request")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void request(
      Authentication authentication,
      @PathVariable UUID applicationId,
      @RequestBody @Valid WithdrawalReason request) {
    withdrawal.request(
        applicationId, core.syncCurrentUser(authentication).user().id(), request.reason());
  }

  @RequiresPermission(
      value = "ADMISSIONS_APPLICATION_WITHDRAW",
      name = "Record application withdrawal",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/decision")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void decide(
      Authentication authentication,
      @PathVariable UUID applicationId,
      @RequestBody @Valid WithdrawalReason request) {
    withdrawal.decide(applicationId, core.syncCurrentUser(authentication), request.reason());
  }
}
