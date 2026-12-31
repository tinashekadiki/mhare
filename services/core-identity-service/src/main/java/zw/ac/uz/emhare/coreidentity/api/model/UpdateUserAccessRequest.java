package zw.ac.uz.emhare.coreidentity.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.UserAssignmentChanges;

/**
 * @author Tinashe K
 */
public record UpdateUserAccessRequest(
    @Valid UpdateUserRequest profile, @NotNull @Valid UserAssignmentChanges changes) {}
