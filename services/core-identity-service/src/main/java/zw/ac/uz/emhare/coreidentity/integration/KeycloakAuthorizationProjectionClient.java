package zw.ac.uz.emhare.coreidentity.integration;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationKeycloakProjectionPort;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType;

/** Keycloak client-role projection for governed application roles. @author Tinashe K */
@Component
public class KeycloakAuthorizationProjectionClient implements AuthorizationKeycloakProjectionPort {

  private static final ParameterizedTypeReference<List<KeycloakClientRepresentation>> CLIENTS =
      new ParameterizedTypeReference<>() {};
  private static final ParameterizedTypeReference<List<KeycloakRoleRepresentation>> ROLES =
      new ParameterizedTypeReference<>() {};
  private final RestClient restClient;
  private final String realm;
  private final String administrationClientId;
  private final String administrationClientSecret;
  private final String projectionClientId;
  private final String permissionClientId;

  @Autowired
  public KeycloakAuthorizationProjectionClient(
      org.springframework.core.env.Environment environment) {
    this(
        RestClient.builder(),
        environment.getRequiredProperty("emhare.identity-provisioning.keycloak.server-url"),
        environment.getRequiredProperty("emhare.identity-provisioning.keycloak.realm"),
        environment.getRequiredProperty("emhare.identity-provisioning.keycloak.client-id"),
        environment.getRequiredProperty("emhare.identity-provisioning.keycloak.client-secret"),
        environment.getProperty(
            "emhare.authorization.keycloak.projection-client-id", "emhare-authorization"),
        environment.getProperty(
            "emhare.authorization.keycloak.permission-client-id", "emhare-permissions"));
  }

  KeycloakAuthorizationProjectionClient(
      RestClient.Builder restClientBuilder,
      String serverUrl,
      String realm,
      String administrationClientId,
      String administrationClientSecret,
      String projectionClientId) {
    this(
        restClientBuilder,
        serverUrl,
        realm,
        administrationClientId,
        administrationClientSecret,
        projectionClientId,
        "emhare-permissions");
  }

  /**
   * @param permissionClientId ADR-0023: permission roles live on their own client, so the web
   *     token's client-role mapper (limited to the projection client) never carries them.
   */
  KeycloakAuthorizationProjectionClient(
      RestClient.Builder restClientBuilder,
      String serverUrl,
      String realm,
      String administrationClientId,
      String administrationClientSecret,
      String projectionClientId,
      String permissionClientId) {
    this.restClient =
        restClientBuilder
            .clone()
            .baseUrl(removeTrailingSlash(serverUrl))
            .requestInterceptor(tokens::intercept)
            .build();
    this.realm = requireText(realm, "Keycloak realm");
    this.administrationClientId =
        requireText(administrationClientId, "Keycloak administration client id");
    this.administrationClientSecret =
        requireText(administrationClientSecret, "Keycloak administration client secret");
    this.projectionClientId = requireText(projectionClientId, "Keycloak projection client id");
    this.permissionClientId = requireText(permissionClientId, "Keycloak permission client id");
  }

  @Override
  public void upsertClientRole(String roleCode, String roleName, String description) {
    upsertNamedRole(
        projectionClientId,
        keycloakRoleName(roleCode),
        roleName,
        description,
        Map.of("emhareRoleCode", List.of(requireText(roleCode, "Role code"))));
  }

  @Override
  public void upsertPermissionRole(String permissionCode, String name, String description) {
    upsertNamedRole(
        permissionClientId,
        keycloakPermissionName(permissionCode),
        name,
        description,
        Map.of("emharePermissionCode", List.of(requireText(permissionCode, "Permission code"))));
  }

  @Override
  public void setRolePermissions(String roleCode, java.util.Set<String> permissionCodes) {
    String token = accessToken();
    String clientUuid = projectionClientUuid(token);
    String permissionClientUuid = clientUuid(token, permissionClientId);
    String roleName = keycloakRoleName(roleCode);
    String compositesPath =
        "/admin/realms/{realm}/clients/{clientUuid}/roles/{roleName}/composites";
    try {
      List<KeycloakRoleRepresentation> current =
          restClient
              .get()
              .uri(
                  compositesPath + "/clients/{permissionClientUuid}",
                  realm,
                  clientUuid,
                  roleName,
                  permissionClientUuid)
              .header(HttpHeaders.AUTHORIZATION, bearer(token))
              .retrieve()
              .body(ROLES);
      java.util.Set<String> wanted =
          permissionCodes.stream()
              .map(this::keycloakPermissionName)
              .collect(java.util.stream.Collectors.toSet());
      List<KeycloakRoleRepresentation> existing = current == null ? List.of() : current;
      List<KeycloakRoleRepresentation> stale =
          existing.stream()
              .filter(role -> role.name().startsWith(PERMISSION_ROLE_PREFIX))
              .filter(role -> !wanted.contains(role.name()))
              .toList();
      java.util.Set<String> present =
          existing.stream()
              .map(KeycloakRoleRepresentation::name)
              .collect(java.util.stream.Collectors.toSet());
      List<KeycloakRoleRepresentation> missing = new java.util.ArrayList<>();
      for (String permissionRole : wanted) {
        if (!present.contains(permissionRole)) {
          KeycloakRoleRepresentation role = clientRole(token, permissionClientUuid, permissionRole);
          if (role == null) {
            throw new ServiceDependencyUnavailableException(
                "Keycloak permission role is pending: " + permissionRole + ".", null);
          }
          missing.add(role);
        }
      }
      if (!missing.isEmpty()) {
        restClient
            .post()
            .uri(compositesPath, realm, clientUuid, roleName)
            .header(HttpHeaders.AUTHORIZATION, bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .body(missing)
            .retrieve()
            .toBodilessEntity();
      }
      if (!stale.isEmpty()) {
        restClient
            .method(org.springframework.http.HttpMethod.DELETE)
            .uri(compositesPath, realm, clientUuid, roleName)
            .header(HttpHeaders.AUTHORIZATION, bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .body(stale)
            .retrieve()
            .toBodilessEntity();
      }
    } catch (RestClientException exception) {
      throw unavailable("Keycloak could not set permissions of role " + roleCode + ".", exception);
    }
  }

  private void upsertNamedRole(
      String clientId,
      String keycloakRoleName,
      String roleName,
      String description,
      Map<String, List<String>> attributes) {
    String token = accessToken();
    String clientUuid = clientUuid(token, clientId);
    KeycloakRoleRepresentation existing = clientRole(token, clientUuid, keycloakRoleName);
    Map<String, Object> payload =
        Map.of(
            "name", keycloakRoleName,
            "description", requireText(description, "Role description"),
            "attributes", attributes);
    try {
      if (existing == null) {
        restClient
            .post()
            .uri("/admin/realms/{realm}/clients/{clientUuid}/roles", realm, clientUuid)
            .header(HttpHeaders.AUTHORIZATION, bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .body(payload)
            .retrieve()
            .toBodilessEntity();
      } else {
        restClient
            .put()
            .uri(
                "/admin/realms/{realm}/clients/{clientUuid}/roles/{roleName}",
                realm,
                clientUuid,
                keycloakRoleName)
            .header(HttpHeaders.AUTHORIZATION, bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .body(payload)
            .retrieve()
            .toBodilessEntity();
      }
    } catch (RestClientException exception) {
      throw unavailable("Keycloak could not project role " + roleName + ".", exception);
    }
  }

  @Override
  public void assignClientRole(
      AuthorizationPrincipalType principalType,
      String principalReference,
      UUID keycloakUserId,
      String roleCode) {
    changeRoleMapping(principalType, principalReference, keycloakUserId, roleCode, true);
  }

  @Override
  public void removeClientRole(
      AuthorizationPrincipalType principalType,
      String principalReference,
      UUID keycloakUserId,
      String roleCode) {
    changeRoleMapping(principalType, principalReference, keycloakUserId, roleCode, false);
  }

  @Override
  public boolean hasClientRole(
      AuthorizationPrincipalType principalType,
      String principalReference,
      UUID keycloakUserId,
      String roleCode) {
    String token = accessToken();
    String clientUuid = projectionClientUuid(token);
    String subjectPath =
        subjectRoleMappingPath(
            token, principalType, principalReference, keycloakUserId, clientUuid);
    try {
      List<KeycloakRoleRepresentation> roles =
          restClient
              .get()
              .uri(
                  subjectPath,
                  realm,
                  subjectIdentifier(token, principalType, principalReference, keycloakUserId),
                  clientUuid)
              .header(HttpHeaders.AUTHORIZATION, bearer(token))
              .retrieve()
              .body(ROLES);
      String expectedRoleName = keycloakRoleName(roleCode);
      return roles != null && roles.stream().anyMatch(role -> expectedRoleName.equals(role.name()));
    } catch (RestClientException exception) {
      throw unavailable("Keycloak role drift could not be checked.", exception);
    }
  }

  private void changeRoleMapping(
      AuthorizationPrincipalType principalType,
      String principalReference,
      UUID keycloakUserId,
      String roleCode,
      boolean assign) {
    String token = accessToken();
    String clientUuid = projectionClientUuid(token);
    KeycloakRoleRepresentation role = clientRole(token, clientUuid, keycloakRoleName(roleCode));
    if (role == null) {
      throw new IllegalStateException("The projected Keycloak client role does not exist.");
    }
    String subjectId = subjectIdentifier(token, principalType, principalReference, keycloakUserId);
    String path =
        principalType == AuthorizationPrincipalType.USER
            ? "/admin/realms/{realm}/users/{subjectId}/role-mappings/clients/{clientUuid}"
            : "/admin/realms/{realm}/groups/{subjectId}/role-mappings/clients/{clientUuid}";
    try {
      RestClient.RequestBodySpec request =
          (assign ? restClient.post() : restClient.method(HttpMethod.DELETE))
              .uri(path, realm, subjectId, clientUuid);
      request
          .header(HttpHeaders.AUTHORIZATION, bearer(token))
          .contentType(MediaType.APPLICATION_JSON)
          .body(List.of(role))
          .retrieve()
          .toBodilessEntity();
    } catch (RestClientException exception) {
      throw unavailable("Keycloak role mapping could not be synchronized.", exception);
    }
  }

  private String subjectRoleMappingPath(
      String token,
      AuthorizationPrincipalType principalType,
      String principalReference,
      UUID keycloakUserId,
      String clientUuid) {
    return principalType == AuthorizationPrincipalType.USER
        ? "/admin/realms/{realm}/users/{subjectId}/role-mappings/clients/{clientUuid}"
        : "/admin/realms/{realm}/groups/{subjectId}/role-mappings/clients/{clientUuid}";
  }

  private String subjectIdentifier(
      String token,
      AuthorizationPrincipalType principalType,
      String principalReference,
      UUID keycloakUserId) {
    if (principalType == AuthorizationPrincipalType.USER) {
      if (keycloakUserId == null) {
        throw new IllegalStateException("The assigned Core user is not linked to Keycloak.");
      }
      return keycloakUserId.toString();
    }
    String groupPath = requireText(principalReference, "Keycloak group path");
    if (!groupPath.startsWith("/")) {
      throw new IllegalArgumentException("The Keycloak group reference must be a full group path.");
    }
    try {
      KeycloakGroupRepresentation group =
          restClient
              .get()
              .uri(
                  uriBuilder ->
                      uriBuilder
                          .path("/admin/realms/{realm}/group-by-path")
                          .path(groupPath)
                          .build(realm))
              .header(HttpHeaders.AUTHORIZATION, bearer(token))
              .retrieve()
              .body(KeycloakGroupRepresentation.class);
      if (group == null || group.id() == null || !groupPath.equals(group.path())) {
        throw new IllegalStateException("The assigned Keycloak group was not found.");
      }
      return group.id();
    } catch (RestClientResponseException exception) {
      if (exception.getStatusCode().value() == 404) {
        throw new IllegalStateException("The assigned Keycloak group was not found.", exception);
      }
      throw unavailable("Keycloak group lookup failed.", exception);
    } catch (RestClientException exception) {
      throw unavailable("Keycloak group lookup failed.", exception);
    }
  }

  /** Resolve membership for an administrator inspecting another user's access. */
  public java.util.Set<String> userGroupPaths(UUID subject) {
    var paths = new java.util.HashSet<String>();
    String token = accessToken();
    for (int offset = 0; ; offset += 100) {
      var page =
          restClient
              .get()
              .uri(
                  "/admin/realms/{realm}/users/{id}/groups?first={first}&max=100",
                  realm,
                  subject,
                  offset)
              .header(HttpHeaders.AUTHORIZATION, bearer(token))
              .retrieve()
              .body(KeycloakGroupRepresentation[].class);
      if (page == null) throw new IllegalStateException("Membership lookup returned no data.");
      int previous = paths.size();
      for (var group : page) paths.add(requireText(group.path(), "Group path"));
      if (page.length < 100) return java.util.Set.copyOf(paths);
      if (paths.size() == previous)
        throw new IllegalStateException("Membership lookup did not advance.");
    }
  }

  private String projectionClientUuid(String token) {
    return clientUuid(token, projectionClientId);
  }

  private String clientUuid(String token, String clientId) {
    try {
      List<KeycloakClientRepresentation> clients =
          restClient
              .get()
              .uri(
                  uriBuilder ->
                      uriBuilder
                          .path("/admin/realms/{realm}/clients")
                          .queryParam("clientId", clientId)
                          .build(realm))
              .header(HttpHeaders.AUTHORIZATION, bearer(token))
              .retrieve()
              .body(CLIENTS);
      return (clients == null ? List.<KeycloakClientRepresentation>of() : clients)
          .stream()
              .filter(client -> clientId.equals(client.clientId()))
              .map(KeycloakClientRepresentation::id)
              .findFirst()
              .orElseThrow(
                  () ->
                      new IllegalStateException(
                          "Keycloak projection client not found: " + clientId + "."));
    } catch (RestClientResponseException exception) {
      throw unavailable(
          "Keycloak projection client lookup failed for "
              + clientId
              + " (HTTP "
              + exception.getStatusCode().value()
              + ").",
          exception);
    } catch (RestClientException exception) {
      throw unavailable(
          "Keycloak projection client lookup failed for " + clientId + ".", exception);
    }
  }

  private KeycloakRoleRepresentation clientRole(String token, String clientUuid, String roleName) {
    try {
      return restClient
          .get()
          .uri(
              "/admin/realms/{realm}/clients/{clientUuid}/roles/{roleName}",
              realm,
              clientUuid,
              roleName)
          .header(HttpHeaders.AUTHORIZATION, bearer(token))
          .retrieve()
          .body(KeycloakRoleRepresentation.class);
    } catch (RestClientResponseException exception) {
      if (exception.getStatusCode().value() == 404) {
        return null;
      }
      throw unavailable("Keycloak client role lookup failed.", exception);
    } catch (RestClientException exception) {
      throw unavailable("Keycloak client role lookup failed.", exception);
    }
  }

  private final ServiceAccountTokens tokens = new ServiceAccountTokens(System::nanoTime);

  private String accessToken() {
    return tokens.get(this::requestToken);
  }

  private ServiceAccountTokens.Grant requestToken() {
    MultiValueMap<String, String> tokenRequest = new LinkedMultiValueMap<>();
    tokenRequest.add("grant_type", "client_credentials");
    tokenRequest.add("client_id", administrationClientId);
    tokenRequest.add("client_secret", administrationClientSecret);
    try {
      ServiceAccountTokens.Grant response =
          restClient
              .post()
              .uri("/realms/{realm}/protocol/openid-connect/token", realm)
              .contentType(MediaType.APPLICATION_FORM_URLENCODED)
              .body(tokenRequest)
              .retrieve()
              .body(ServiceAccountTokens.Grant.class);
      if (response == null || response.accessToken() == null || response.accessToken().isBlank()) {
        throw new IllegalStateException("Keycloak returned no administration token.");
      }
      return response;
    } catch (RestClientException exception) {
      throw unavailable("Keycloak projection authentication failed.", exception);
    }
  }

  private static final String PERMISSION_ROLE_PREFIX = "emhare-perm-";

  private String keycloakPermissionName(String permissionCode) {
    return PERMISSION_ROLE_PREFIX
        + requireText(permissionCode, "Permission code").toLowerCase(Locale.ROOT).replace('_', '-');
  }

  private String keycloakRoleName(String roleCode) {
    return "emhare-role-"
        + requireText(roleCode, "Role code").toLowerCase(Locale.ROOT).replace('_', '-');
  }

  private String bearer(String token) {
    return "Bearer " + token;
  }

  private ServiceDependencyUnavailableException unavailable(
      String message, RestClientException exception) {
    return new ServiceDependencyUnavailableException(message, exception);
  }

  private static String removeTrailingSlash(String value) {
    String normalized = requireText(value, "Keycloak server URL");
    return normalized.endsWith("/") ? normalized.substring(0, normalized.length() - 1) : normalized;
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(label + " is required.");
    }
    return value.trim();
  }

  record KeycloakClientRepresentation(String id, String clientId) {}

  record KeycloakRoleRepresentation(String id, String name, String description) {}

  record KeycloakGroupRepresentation(String id, String name, String path) {}
}
