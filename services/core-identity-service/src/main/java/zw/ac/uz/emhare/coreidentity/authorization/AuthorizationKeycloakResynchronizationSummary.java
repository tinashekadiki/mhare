package zw.ac.uz.emhare.coreidentity.authorization;

/**
 * Counts of Keycloak projections queued by a full resynchronization.
 *
 * @author Tinashe K
 */
public record AuthorizationKeycloakResynchronizationSummary(
    int permissionRoles, int clientRoles, int publishedRoleComposites, int assignmentMappings) {}
