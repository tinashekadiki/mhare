package zw.ac.uz.emhare.admissions.api.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Direct rolling-admissions command bodies. @author Tinashe K */
public final class RollingAdmissionsRequests {
  private RollingAdmissionsRequests() {}

  public record PostalDispatchRequest(
      @jakarta.validation.constraints.NotNull java.util.UUID requestId,
      @NotBlank @Size(max = 250) String recipientAddress,
      @Size(max = 200) String trackingReference,
      @jakarta.validation.constraints.NotNull java.time.Instant postedAt) {}

  public record EligibilityResolutionRequest(
      @NotBlank String outcome, @NotBlank @Size(min = 10, max = 1000) String reason) {}

  public record AcademicRecommendationRequest(
      @NotBlank String recommendation, @NotBlank @Size(min = 10, max = 1000) String reason) {}

  public record RecommendationReturnRequest(@NotBlank @Size(min = 10, max = 1000) String reason) {}

  public record AdmissionDecisionRequest(
      @NotBlank String decision, @NotBlank @Size(min = 10, max = 1000) String reason) {}

  public record RejectionReversalRequest(@NotBlank @Size(min = 10, max = 1000) String reason) {}

  public record ProgrammeAssignmentRequest(
      @jakarta.validation.constraints.NotNull java.util.UUID programmeId,
      @Size(max = 20) java.util.List<java.util.@jakarta.validation.constraints.NotNull UUID> entryOptionIds,
      @NotBlank @Size(min = 10, max = 1000) String reason) {}

  public record UpdateOfferRequest(
      @NotBlank String offerType,
      @Size(max = 4000) String conditionsText,
      @Size(max = 40) java.util.List<@jakarta.validation.Valid ConditionInput> conditions) {}

  public record ConditionInput(
      @NotBlank @Size(max = 1000) String description, java.time.LocalDate dueDate) {}

  public record EmailRetryRequest(@NotBlank @Size(min = 10, max = 1000) String reason) {}
}
