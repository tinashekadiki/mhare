package zw.ac.uz.emhare.coreidentity.rbac.application.command;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.UUID;
import zw.ac.uz.emhare.common.contact.PhoneNumbers;
import zw.ac.uz.emhare.coreidentity.rbac.*;

/**
 * @author Tinashe K
 */
public record ProvisionUserAccessCommand(
    UUID administratorId,
    UUID keycloakUserId,
    @NotBlank String username,
    @Email @NotBlank String email,
    @NotBlank String displayName,
    String phoneNumber,
    @NotEmpty List<@Valid ProvisionedRoleAssignmentCommand> roleAssignments) {
  public ProvisionUserAccessCommand {
    phoneNumber = PhoneNumbers.optional(phoneNumber);
  }
}
