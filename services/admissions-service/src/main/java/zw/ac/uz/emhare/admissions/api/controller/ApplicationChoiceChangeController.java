package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.admissions.application.*;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceSelection;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.common.security.permission.*;

@RestController
@RequestMapping("/api/admissions")
@PermissionGroup(code = "ADMISSIONS_CASEWORK", name = "Admissions casework")
public class ApplicationChoiceChangeController {
  private final ApplicationChoiceChangeService changes;
  private final CoreIdentityClient core;

  public ApplicationChoiceChangeController(
      ApplicationChoiceChangeService changes, CoreIdentityClient core) {
    this.changes = changes;
    this.core = core;
  }

  public record Period(
      Instant opensAt,
      Instant closesAt,
      Long expectedVersion,
      @NotBlank @Size(min = 10, max = 1000) String reason) {}

  public record Request(
      @NotNull UUID requestId,
      @NotEmpty List<@NotNull ProgrammeChoiceSelection> choices,
      @NotBlank @Size(min = 10, max = 1000) String reason) {}

  public record Decision(
      @NotNull Boolean approved, @NotBlank @Size(min = 10, max = 1000) String reason) {}

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @GetMapping("/intakes/{id}/choice-change-period")
  public ApplicationChoiceChangeService.Window window(@PathVariable UUID id) {
    return changes.window(id);
  }

  @RequiresPermission(
      value = "ADMISSIONS_SETUP_MANAGE",
      name = "Manage admissions setup",
      risk = PermissionRisk.ELEVATED)
  @PutMapping("/intakes/{id}/choice-change-period")
  public ApplicationChoiceChangeService.Window configure(
      @PathVariable UUID id, @Valid @RequestBody Period request) {
    return changes.configure(
        id, request.opensAt(), request.closesAt(), request.expectedVersion(), request.reason());
  }

  @SelfServiceEndpoint
  @GetMapping("/applications/{id}/choice-changes")
  public ApplicationChoiceChangeService.CaseView mine(
      @PathVariable UUID id, Authentication auth, @RequestParam Map<String, String> params) {
    return changes.inspect(id, core.syncCurrentUser(auth), false, params);
  }

  @SelfServiceEndpoint
  @PostMapping("/applications/{id}/choice-changes")
  public void request(
      @PathVariable UUID id, Authentication auth, @Valid @RequestBody Request request) {
    changes.request(
        id, core.syncCurrentUser(auth), request.requestId(), request.choices(), request.reason());
  }

  @RequiresPermission(
      value = "ADMISSIONS_CHOICE_CHANGE_DECIDE",
      name = "Review applicant choice changes",
      risk = PermissionRisk.ELEVATED)
  @GetMapping("/applications/{id}/choice-changes/review")
  public ApplicationChoiceChangeService.CaseView review(
      @PathVariable UUID id, Authentication auth, @RequestParam Map<String, String> params) {
    return changes.inspect(id, core.syncCurrentUser(auth), true, params);
  }

  @RequiresPermission(
      value = "ADMISSIONS_CHOICE_CHANGE_DECIDE",
      name = "Review applicant choice changes",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/applications/{id}/choice-changes/{changeId}/decision")
  public void decide(
      @PathVariable UUID id,
      @PathVariable UUID changeId,
      Authentication auth,
      @Valid @RequestBody Decision request) {
    changes.decide(id, changeId, core.syncCurrentUser(auth), request.approved(), request.reason());
  }
}
