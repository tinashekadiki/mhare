package zw.ac.uz.emhare.admissions.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import zw.ac.uz.emhare.admissions.api.model.ConfigureApplicationRouteRequest.ProgrammeMappingInput;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeScope;

/** Initial programme rules and evidence options for a new application type. @author Tinashe K */
public record CreateConfiguredApplicationTypeRequest(
    @NotNull @Valid CreateApplicationTypeRequest type,
    @NotNull @Valid ProgrammeScope programmeScope,
    @NotNull @Size(max = 5000) List<@NotNull @Valid ProgrammeMappingInput> programmes,
    boolean feeFree,
    boolean activate,
    boolean researchOnly,
    boolean referenceLetterRequired,
    @NotBlank @Size(min = 10, max = 1000) String changeReason) {}
