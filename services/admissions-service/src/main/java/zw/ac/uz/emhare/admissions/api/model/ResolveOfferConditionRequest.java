package zw.ac.uz.emhare.admissions.api.model;

import jakarta.validation.constraints.NotBlank;
import zw.ac.uz.emhare.admissions.*;

/**
 * @author Tinashe K
 */
public record ResolveOfferConditionRequest(
    @NotBlank String resolution, @jakarta.validation.constraints.Size(max = 1000) String notes) {}
