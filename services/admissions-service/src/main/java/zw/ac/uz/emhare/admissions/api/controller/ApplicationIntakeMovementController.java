package zw.ac.uz.emhare.admissions.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.admissions.application.ApplicationIntakeMovementService;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.common.security.permission.*;

/** Records a separate outcome for every selected application. @author Tinashe K */
@RestController
@RequestMapping("/api/admissions/intake-moves")
@PermissionGroup(code = "ADMISSIONS_CASEWORK", name = "Admissions casework")
public class ApplicationIntakeMovementController {
  private final ApplicationIntakeMovementService service;
  private final CoreIdentityClient core;

  public ApplicationIntakeMovementController(
      ApplicationIntakeMovementService service, CoreIdentityClient core) {
    this.service = service;
    this.core = core;
  }

  public record CaseRequest(
      @NotNull UUID applicationId, @NotNull UUID requestId, @NotNull UUID origin) {}

  public record Move(
      @NotNull UUID destination,
      @NotBlank @Size(min = 10, max = 1000) String reason,
      @NotEmpty @Size(max = 100) List<@Valid @NotNull CaseRequest> cases) {}

  public record Outcome(
      UUID applicationId, ApplicationIntakeMovementService.Result movement, String problem) {}

  @PostMapping
  @RequiresPermission(
      value = "ADMISSIONS_INTAKE_MOVE",
      name = "Move eligible applicants between intakes",
      risk = PermissionRisk.ELEVATED)
  public List<Outcome> move(
      Authentication auth,
      @RequestHeader("Authorization") String authorization,
      @Valid @RequestBody Move request) {
    var staff = core.syncCurrentUser(auth);
    List<Outcome> outcomes = new ArrayList<>();
    for (var item : request.cases()) {
      try {
        outcomes.add(
            new Outcome(
                item.applicationId(),
                service.move(
                    item.applicationId(),
                    item.requestId(),
                    item.origin(),
                    request.destination(),
                    request.reason(),
                    staff,
                    authorization),
                null));
      } catch (IllegalStateException | IllegalArgumentException | AccessDeniedException exception) {
        outcomes.add(new Outcome(item.applicationId(), null, exception.getMessage()));
      } catch (org.springframework.web.client.RestClientException
          | zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException unavailable) {
        outcomes.add(
            new Outcome(
                item.applicationId(),
                null,
                "A required service could not confirm the move. Retry with the same request."));
      }
    }
    return outcomes;
  }
}
