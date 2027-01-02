package zw.ac.uz.emhare.coreidentity.rbac.application.command;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import zw.ac.uz.emhare.common.contact.PhoneNumbers;
import zw.ac.uz.emhare.coreidentity.rbac.*;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.UserStatus;

public record UpdateUserCommand(
    @NotBlank String displayName, String phoneNumber, @NotNull UserStatus status) {
  public UpdateUserCommand {
    phoneNumber = PhoneNumbers.optional(phoneNumber);
  }
}
