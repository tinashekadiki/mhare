package zw.ac.uz.emhare.coreidentity.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.UUID;
import zw.ac.uz.emhare.coreidentity.*;

/**
 * Provisions a staff identity. The username is always the email; {@code username} is accepted only
 * for backward compatibility and is ignored.
 *
 * @author Tinashe K
 */
public record ProvisionUserAccessRequest(
    UUID keycloakUserId,
    String username,
    @Email @NotBlank String email,
    @NotBlank String displayName,
    String phoneNumber,
    @NotEmpty List<@Valid ProvisionedRoleAssignmentRequest> roleAssignments) {}
