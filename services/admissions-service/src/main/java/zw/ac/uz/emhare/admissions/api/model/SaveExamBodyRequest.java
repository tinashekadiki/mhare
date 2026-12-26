package zw.ac.uz.emhare.admissions.api.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * @author Tinashe K
 */
public record SaveExamBodyRequest(
    @NotBlank @Size(max = 50) String code,
    @NotBlank @Size(max = 150) String name,
    UUID countryId,
    @NotNull Boolean active,
    @Min(0) long expectedVersion) {}
