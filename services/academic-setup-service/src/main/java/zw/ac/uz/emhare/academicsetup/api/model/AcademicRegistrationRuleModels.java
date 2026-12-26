package zw.ac.uz.emhare.academicsetup.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import zw.ac.uz.emhare.academicsetup.domain.model.CurriculumModuleRequirement;
import zw.ac.uz.emhare.academicsetup.domain.model.ModuleOfferingPolicy;

/** Academic Setup registration-rule administration contracts. @author Tinashe K */
public final class AcademicRegistrationRuleModels {
  private AcademicRegistrationRuleModels() {}

  public record CreateModuleRequirement(
      @NotNull UUID curriculumModuleId,
      @NotNull UUID requiredCurriculumModuleId,
      @NotNull CurriculumModuleRequirement.Type requirementType,
      @DecimalMin("0") @DecimalMax("100") BigDecimal minimumMark,
      @jakarta.validation.constraints.Size(max = 1000) String reason) {}

  public record CreateModuleOfferingPolicy(
      @NotNull UUID academicPeriodId,
      @NotNull UUID curriculumModuleId,
      @Min(1) Integer capacityLimit,
      @Valid List<TimetableSlot> timetableSlots,
      @jakarta.validation.constraints.Size(max = 1000) String reason) {}

  public record TimetableSlot(
      @NotBlank String dayOfWeek, @NotBlank String startsAt, @NotBlank String endsAt) {
    public TimetableSlot {
      if (dayOfWeek == null
          || dayOfWeek.isBlank()
          || startsAt == null
          || startsAt.isBlank()
          || endsAt == null
          || endsAt.isBlank()) {
        throw new IllegalArgumentException("Timetable day, start, and end are required.");
      }
      java.time.DayOfWeek.valueOf(dayOfWeek.toUpperCase(java.util.Locale.ROOT));
      java.time.LocalTime start = java.time.LocalTime.parse(startsAt);
      java.time.LocalTime end = java.time.LocalTime.parse(endsAt);
      if (!end.isAfter(start)) {
        throw new IllegalArgumentException("Timetable slot end must follow its start.");
      }
    }
  }

  public record VersionedApproval(@Min(0) long expectedVersion) {}

  public record ModuleRequirementSummary(
      UUID id,
      UUID curriculumModuleId,
      String moduleCode,
      UUID requiredCurriculumModuleId,
      String requiredModuleCode,
      CurriculumModuleRequirement.Type requirementType,
      BigDecimal minimumMark,
      CurriculumModuleRequirement.Status status,
      String reason,
      UUID createdByUserId,
      UUID approvedByUserId,
      Instant approvedAt,
      long version) {}

  public record ModuleOfferingPolicySummary(
      UUID id,
      UUID academicPeriodId,
      UUID curriculumModuleId,
      String moduleCode,
      Integer capacityLimit,
      String timetableSlotsJson,
      ModuleOfferingPolicy.Status status,
      String reason,
      UUID createdByUserId,
      UUID approvedByUserId,
      Instant approvedAt,
      long version) {}
}
