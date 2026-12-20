package zw.ac.uz.emhare.admissions.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * @author Tinashe K
 */
public record IntakeCoverageRequest(
    UUID intakeId,
    @NotNull @Size(min = 1, max = 100) List<@NotNull UUID> programmeLevelIds,
    @NotNull @Size(max = 500) List<@NotNull UUID> programmeIds) {}
