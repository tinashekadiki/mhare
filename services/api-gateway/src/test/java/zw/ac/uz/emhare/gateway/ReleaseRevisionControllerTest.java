package zw.ac.uz.emhare.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.client.DefaultServiceInstance;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.http.ResponseEntity;

/**
 * @author Tinashe K
 */
class ReleaseRevisionControllerTest {

  @Test
  void listsTheRunningCommitsOfEveryExpectedService() {
    DiscoveryClient discoveryClient = mock(DiscoveryClient.class);
    when(discoveryClient.getInstances("core-identity-service"))
        .thenReturn(
            List.of(
                instance("core-1", "core-identity-service", "b11fa8e"),
                instance("core-2", "core-identity-service", "0209bf2")));
    when(discoveryClient.getInstances("finance-service"))
        .thenReturn(List.of(instance("finance-1", "finance-service", null)));
    when(discoveryClient.getInstances("dining-service")).thenReturn(List.of());
    GatewayServiceTopologyProperties properties = new GatewayServiceTopologyProperties();
    properties.setExpectedServiceIds(
        List.of("core-identity-service", "finance-service", "dining-service"));

    ResponseEntity<Map<String, Object>> response =
        new ReleaseRevisionController(properties, discoveryClient, "0209bf2").release();

    assertEquals("no-store", response.getHeaders().getCacheControl());
    assertEquals("0209bf2", response.getBody().get("gateway"));
    assertEquals(
        Map.of(
            "core-identity-service", Map.of("0209bf2", 1, "b11fa8e", 1),
            "finance-service", Map.of("unknown", 1),
            "dining-service", Map.of()),
        response.getBody().get("services"));
  }

  private static ServiceInstance instance(String id, String service, String revision) {
    return new DefaultServiceInstance(
        id,
        service,
        "localhost",
        8080,
        false,
        revision == null
            ? Map.of()
            : Map.of(ReleaseRevisionController.REVISION_METADATA_KEY, revision));
  }
}
