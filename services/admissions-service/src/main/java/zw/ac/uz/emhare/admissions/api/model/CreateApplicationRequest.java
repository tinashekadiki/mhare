package zw.ac.uz.emhare.admissions.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import zw.ac.uz.emhare.admissions.*;
import zw.ac.uz.emhare.admissions.domain.model.EntryType;

public record CreateApplicationRequest(
    @jakarta.validation.constraints.NotBlank String applicantCategoryCode,
    @NotNull UUID intakeId,
    @NotNull UUID applicationTypeId,
    EntryType entryType,
    @NotNull @Size(max = 20) List<@NotNull UUID> programmeIds) {}
