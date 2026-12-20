package zw.ac.uz.emhare.academicsetup.api.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * A bounded draft intake selection can exceed the gateway's query-string limit. @author Tinashe K
 */
public record IntakeProgrammePageRequest(
    @NotNull @Size(min = 1, max = 100) List<@NotNull UUID> programmeLevelIds,
    @NotNull @Size(max = 500) List<@NotNull UUID> programmeIds,
    @Min(0) int page,
    @Min(1) @Max(100) int size,
    @NotNull @Size(max = 250) String search) {}
