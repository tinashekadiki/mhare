package zw.ac.uz.emhare.admissions.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import zw.ac.uz.emhare.admissions.domain.model.QualificationAwardType;
import zw.ac.uz.emhare.admissions.domain.model.QualificationLevel;

/** A complete draft stage, including the revisions being replaced. @author Tinashe K */
public record QualificationStageRequest(
    @NotNull QualificationLevel level,
    UUID schoolId,
    @NotNull @Valid SchoolAttendanceRequest school,
    @NotNull UUID countryId,
    @NotNull UUID documentId,
    QualificationAwardType awardTypeCode,
    @Size(max = 200) String qualificationName,
    @Min(1900) @Max(2200) Integer yearWritten,
    @Positive Integer durationMonths,
    @NotNull @Size(max = 20) List<@NotNull @Valid SubjectRow> results,
    @NotNull @Size(max = 20) Map<UUID, @NotNull @Min(0) Long> versions) {
  public record SubjectRow(
      @NotNull UUID examBodyId,
      @NotNull @Min(1900) @Max(2200) Integer yearWritten,
      UUID subjectId,
      @Size(max = 150) String subjectName,
      @NotBlank @Size(max = 20) String grade) {}
}
