package zw.ac.uz.emhare.admissions.application.command;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import zw.ac.uz.emhare.admissions.application.*;
import zw.ac.uz.emhare.admissions.domain.model.EntryType;

public record CreateApplicationCommand(
    @NotNull UUID applicantUserId,
    @NotNull UUID applicantKeycloakUserId,
    @NotBlank String applicantCategoryCode,
    @NotBlank String firstName,
    @NotBlank String lastName,
    String nationalIdNumber,
    @NotBlank String primaryEmail,
    @NotNull UUID intakeId,
    @NotNull UUID applicationTypeId,
    EntryType entryType,
    @NotNull List<UUID> programmeIds,
    String accountPhone) {
  public CreateApplicationCommand(
      UUID applicantUserId,
      UUID applicantKeycloakUserId,
      String applicantCategoryCode,
      String firstName,
      String lastName,
      String nationalIdNumber,
      String primaryEmail,
      UUID intakeId,
      UUID applicationTypeId,
      EntryType entryType,
      List<UUID> programmeIds) {
    this(
        applicantUserId,
        applicantKeycloakUserId,
        applicantCategoryCode,
        firstName,
        lastName,
        nationalIdNumber,
        primaryEmail,
        intakeId,
        applicationTypeId,
        entryType,
        programmeIds,
        null);
  }
}
