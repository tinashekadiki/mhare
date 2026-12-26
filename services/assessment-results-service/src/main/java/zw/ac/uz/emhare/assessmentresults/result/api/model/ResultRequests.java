package zw.ac.uz.emhare.assessmentresults.result.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import zw.ac.uz.emhare.assessmentresults.result.*;
import zw.ac.uz.emhare.common.persistence.AuditDescription;

/**
 * @author Tinashe K
 */
public final class ResultRequests {
  private ResultRequests() {}

  public record Band(
      @NotNull @Min(0) @Max(100) BigDecimal minimumMark,
      @NotNull @Min(0) @Max(100) BigDecimal maximumMark,
      @NotBlank String grade,
      @NotBlank String remark,
      boolean passing,
      @Min(1) int sortOrder) {}

  public record CreateGradingScheme(
      @NotBlank String code, @NotBlank String name, @NotEmpty List<@Valid Band> bands) {}

  public record CreateResultBatch(@NotNull UUID calculationRunId, @NotNull UUID gradingSchemeId) {}

  public record RequestPublishedResultAmendment(
      @NotNull UUID originalPublishedResultId,
      @NotNull UUID replacementModuleResultId,
      @NotBlank @Size(max = 1000) String reason) {}

  public record BatchTransition(@Min(0) long expectedVersion, @Size(max = 1000) String reason) {
    public Decision decisionFor(String action) {
      if ("submit".equals(action))
        return new Decision(
            expectedVersion, AuditDescription.routine(reason, "Results submitted for moderation."));
      if (reason == null || reason.isBlank())
        throw new IllegalArgumentException("Record the evidence for this result decision.");
      return new Decision(expectedVersion, reason.strip());
    }
  }

  public record Decision(@Min(0) long expectedVersion, @NotBlank @Size(max = 1000) String reason) {}
}
