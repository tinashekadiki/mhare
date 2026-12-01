package zw.ac.uz.emhare.studentrecords.registration.eligibility.api.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Service-owned projection contracts for registration eligibility. @author Tinashe K */
public final class RegistrationEligibilityProjectionRequests {
  private RegistrationEligibilityProjectionRequests() {}

  public record ModuleResultProjection(
      @NotNull UUID studentId,
      @NotNull UUID moduleId,
      UUID curriculumModuleId,
      @NotBlank String moduleCode,
      @Min(0) @Max(100) BigDecimal mark,
      boolean passed,
      @NotNull UUID sourceResultId,
      @Min(0) long sourceVersion,
      Instant publishedAt) {}

  public record ProgressionProjection(
      @NotNull UUID studentId,
      @NotNull UUID programmeEnrolmentId,
      @Min(1) int fromStage,
      @Min(1) int allowedStage,
      @NotBlank String decisionCode,
      boolean progressionAllowed,
      @NotNull UUID sourceDecisionId,
      @Min(0) long sourceVersion,
      Instant decidedAt) {}

  public record FinancialClearanceProjection(
      @NotNull UUID studentId,
      @NotNull UUID programmeEnrolmentId,
      @NotNull UUID academicPeriodId,
      boolean cleared,
      @NotBlank String clearanceCode,
      @NotBlank String reason,
      @NotNull UUID sourceClearanceId,
      @Min(0) long sourceVersion,
      Instant checkedAt) {}
}
