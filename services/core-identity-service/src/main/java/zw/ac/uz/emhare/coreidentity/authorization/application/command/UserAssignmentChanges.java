package zw.ac.uz.emhare.coreidentity.authorization.application.command;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Only explicitly changed direct assignments are submitted. @author Tinashe K */
public record UserAssignmentChanges(
    @NotNull @Size(max = 100) List<@NotNull @Valid Selection> selections,
    @NotNull @Size(max = 100) List<@NotNull UUID> removals,
    @Size(max = 100) List<@NotNull UUID> originalRemovals) {
  public UserAssignmentChanges {
    if (originalRemovals == null) originalRemovals = List.of();
  }

  public UserAssignmentChanges(List<Selection> selections, List<UUID> removals) {
    this(selections, removals, List.of());
  }

  public record Selection(
      UUID assignmentId,
      @NotNull UUID roleBundleId,
      @NotNull Map<@NotBlank String, @NotBlank String> scopeBindings,
      Instant endsAt) {}
}
