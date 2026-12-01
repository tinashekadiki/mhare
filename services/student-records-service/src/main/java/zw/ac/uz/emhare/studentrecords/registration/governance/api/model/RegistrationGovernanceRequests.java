package zw.ac.uz.emhare.studentrecords.registration.governance.api.model;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentType;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverrideScopeType;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowType;

/**
 * @author Tinashe K
 */
public final class RegistrationGovernanceRequests {
  private RegistrationGovernanceRequests() {}

  public record CreateWindow(
      @NotBlank @Size(max = 80) String code,
      @NotBlank @Size(max = 200) String name,
      @NotNull UUID academicPeriodId,
      @NotNull RegistrationWindowType windowType,
      @NotNull Instant opensAt,
      @NotNull Instant closesAt,
      UUID programmeLevelId,
      UUID academicUnitId,
      UUID programmeId,
      StudentType studentType,
      @Min(1) Integer studyStage,
      @Min(0) Integer minimumModuleCount,
      @Min(1) Integer maximumModuleCount,
      @DecimalMin("0.00") BigDecimal minimumCredits,
      @DecimalMin(value = "0.00", inclusive = false) BigDecimal maximumCredits,
      String ruleConfigurationJson) {}

  public record GovernanceDecision(
      @Min(0) long expectedVersion, @NotBlank @Size(max = 1000) String reason) {}

  public record RequestOverride(
      @NotNull UUID studentId,
      @NotNull UUID programmeEnrolmentId,
      @NotNull UUID academicPeriodId,
      @NotBlank @Size(max = 80) String ruleCode,
      UUID moduleId,
      @NotNull RegistrationOverrideScopeType scopeType,
      UUID scopeId,
      @NotNull Instant validFrom,
      @NotNull @Future Instant validUntil,
      @Min(1) int maximumUses,
      @NotBlank @Size(max = 1000) String reason,
      String evidenceJson) {}
}
