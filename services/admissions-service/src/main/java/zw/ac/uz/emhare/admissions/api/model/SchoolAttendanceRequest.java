package zw.ac.uz.emhare.admissions.api.model;

import jakarta.validation.constraints.*;
import java.time.LocalDate;

/**
 * @author Tinashe K
 */
public record SchoolAttendanceRequest(
    @NotBlank @Size(max = 200) String schoolName,
    @NotBlank @Pattern(regexp = "[A-Za-z]{2}") String countryCode,
    @NotNull LocalDate startedOn,
    LocalDate endedOn,
    @Min(0) long expectedVersion) {}
