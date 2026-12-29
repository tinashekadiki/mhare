package zw.ac.uz.emhare.coreidentity.authorization;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import zw.ac.uz.emhare.common.security.permission.PermissionManifest;
import zw.ac.uz.emhare.common.security.permission.PermissionManifestController;
import zw.ac.uz.emhare.common.security.permission.PermissionManifestScanner;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CapabilityDefinition;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CapabilityManifestCommand;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPermissionGroup;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRiskLevel;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType;

/**
 * Keeps the assignable permission catalogue complete: collects Core's own manifest and every
 * running service's manifest (found through service discovery) on a schedule and on demand. A new
 * {@code @RequiresPermission} method therefore becomes assignable shortly after its service starts.
 *
 * <p>Core calls each service directly with its own service-account token; the manifest endpoint is
 * not routed through the gateway.
 *
 * @author Tinashe K
 */
@Component
public class PermissionManifestCollector {

  private static final Logger log = LoggerFactory.getLogger(PermissionManifestCollector.class);
  private static final Set<String> NOT_MANIFEST_PUBLISHERS =
      Set.of("core-identity-service", "api-gateway", "discovery-server");

  private final PermissionManifestScanner ownManifest;
  private final DiscoveryClient discoveryClient;
  private final AuthorizationGovernanceService governanceService;
  private final RestClient restClient;
  private final Environment environment;

  public PermissionManifestCollector(
      PermissionManifestScanner ownManifest,
      DiscoveryClient discoveryClient,
      AuthorizationGovernanceService governanceService,
      Environment environment) {
    this.ownManifest = ownManifest;
    this.discoveryClient = discoveryClient;
    this.governanceService = governanceService;
    this.environment = environment;
    this.restClient = RestClient.create();
  }

  /** Collects on startup (after a short delay) and then periodically. */
  @Scheduled(
      initialDelayString = "${emhare.permissions.collect-initial-delay-ms:30000}",
      fixedDelayString = "${emhare.permissions.collect-interval-ms:300000}")
  public void scheduledCollection() {
    collectAll();
  }

  /** Registers every reachable manifest and reports what happened per service. */
  public List<CollectionResult> collectAll() {
    List<CollectionResult> results = new ArrayList<>();
    results.add(register("core-identity-service", ownManifest.manifest()));
    String token = null;
    for (String serviceId : discoveryClient.getServices()) {
      if (NOT_MANIFEST_PUBLISHERS.contains(serviceId.toLowerCase(Locale.ROOT))) {
        continue;
      }
      List<ServiceInstance> instances = discoveryClient.getInstances(serviceId);
      if (instances.isEmpty()) {
        continue;
      }
      try {
        if (token == null) {
          token = serviceToken();
        }
        PermissionManifest manifest =
            restClient
                .get()
                .uri(instances.getFirst().getUri().resolve(PermissionManifestController.PATH))
                .headers(
                    headers -> {
                      String id = org.slf4j.MDC.get("correlationId");
                      if (id != null) headers.set("X-Correlation-ID", id);
                    })
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .retrieve()
                .body(PermissionManifest.class);
        results.add(register(serviceId, manifest));
      } catch (RuntimeException exception) {
        log.warn(
            "Permission manifest could not be collected from {}. ({})",
            serviceId,
            exception.getClass().getSimpleName());
        results.add(new CollectionResult(serviceId, null, 0, "UNREACHABLE"));
      }
    }
    return results;
  }

  private CollectionResult register(String serviceId, PermissionManifest manifest) {
    if (manifest == null || manifest.capabilities() == null || manifest.capabilities().isEmpty()) {
      return new CollectionResult(serviceId, null, 0, "NO_PERMISSIONS");
    }
    if (!manifest.complete()) {
      // Registering a partial manifest would retire the service's not-yet-annotated capabilities.
      return new CollectionResult(
          serviceId, manifest.serviceCode(), manifest.capabilities().size(), "INCOMPLETE");
    }
    try {
      governanceService.registerCapabilityManifest(
          new CapabilityManifestCommand(
              manifest.serviceCode(),
              manifest.manifestVersion(),
              manifest.capabilities().stream()
                  .map(PermissionManifestCollector::definition)
                  .toList()));
      return new CollectionResult(
          serviceId, manifest.serviceCode(), manifest.capabilities().size(), "REGISTERED");
    } catch (RuntimeException exception) {
      log.warn(
          "Permission manifest from {} was rejected. ({})",
          serviceId,
          exception.getClass().getSimpleName());
      return new CollectionResult(serviceId, manifest.serviceCode(), 0, "REJECTED");
    }
  }

  private static CapabilityDefinition definition(PermissionManifest.Permission permission) {
    Set<AuthorizationScopeType> scopes = new LinkedHashSet<>();
    for (String scope : permission.allowedScopeTypes()) {
      scopes.add(AuthorizationScopeType.valueOf(scope));
    }
    return new CapabilityDefinition(
        permission.code(),
        permission.name(),
        permission.description(),
        AuthorizationRiskLevel.valueOf(permission.riskLevel()),
        scopes,
        permission.groups().stream()
            .map(group -> new AuthorizationPermissionGroup(group.code(), group.name()))
            .toList());
  }

  /**
   * Core's own client-credentials token, accepted by every eMhare service as a signed-in caller.
   */
  private String serviceToken() {
    String serverUrl =
        environment.getRequiredProperty("emhare.identity-provisioning.keycloak.server-url");
    String realm = environment.getRequiredProperty("emhare.identity-provisioning.keycloak.realm");
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("grant_type", "client_credentials");
    form.add(
        "client_id",
        environment.getRequiredProperty("emhare.identity-provisioning.keycloak.client-id"));
    form.add(
        "client_secret",
        environment.getRequiredProperty("emhare.identity-provisioning.keycloak.client-secret"));
    TokenResponse response =
        restClient
            .post()
            .uri(
                serverUrl.replaceAll("/$", "")
                    + "/realms/"
                    + realm
                    + "/protocol/openid-connect/token")
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(form)
            .retrieve()
            .body(TokenResponse.class);
    if (response == null || response.access_token() == null) {
      throw new IllegalStateException("Keycloak returned no service token.");
    }
    return response.access_token();
  }

  /** Outcome per service, shown after a manual synchronization. */
  public record CollectionResult(
      String serviceId, String serviceCode, int permissionCount, String outcome) {}

  @SuppressWarnings("checkstyle:RecordComponentName")
  private record TokenResponse(String access_token) {}
}
