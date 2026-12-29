package zw.ac.uz.emhare.admissions.api.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * @author Tinashe K
 */
public record UpdateApplicationNumberDefaultsRequest(
    @NotNull @Pattern(regexp = "[A-Z]{1,6}") String prefix,
    @NotNull @Min(1) @Max(12) Integer sequenceDigits,
    @NotNull @Min(0) Long version) {}
