package zw.ac.uz.emhare.gateway;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Shows which commit each running backend process was built from, as registered in discovery.
 *
 * @author Tinashe K
 */
@RestController
class ReleaseRevisionController {

  static final String REVISION_METADATA_KEY = "revision";
  static final String UNKNOWN_REVISION = "unknown";

  private final GatewayServiceTopologyProperties topologyProperties;
  private final DiscoveryClient discoveryClient;
  private final String gatewayRevision;

  ReleaseRevisionController(
      GatewayServiceTopologyProperties topologyProperties,
      DiscoveryClient discoveryClient,
      @Value("${EMHARE_SOURCE_REVISION:" + UNKNOWN_REVISION + "}") String gatewayRevision) {
    this.topologyProperties = topologyProperties;
    this.discoveryClient = discoveryClient;
    this.gatewayRevision = gatewayRevision;
  }

  @GetMapping("/api/release")
  ResponseEntity<Map<String, Object>> release() {
    Map<String, Object> services = new LinkedHashMap<>();
    for (String serviceId : topologyProperties.getExpectedServiceIds()) {
      services.put(serviceId, revisionsOf(discoveryClient.getInstances(serviceId)));
    }
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("gateway", gatewayRevision);
    body.put("services", services);
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
  }

  /** Counts running instances per commit, so a half-finished rollout shows both commits. */
  private static Map<String, Integer> revisionsOf(List<ServiceInstance> instances) {
    Map<String, Integer> revisions = new TreeMap<>();
    if (instances == null) {
      return revisions;
    }
    for (ServiceInstance instance : instances) {
      String revision = instance.getMetadata().get(REVISION_METADATA_KEY);
      revisions.merge(
          revision == null || revision.isBlank() ? UNKNOWN_REVISION : revision, 1, Integer::sum);
    }
    return revisions;
  }
}
