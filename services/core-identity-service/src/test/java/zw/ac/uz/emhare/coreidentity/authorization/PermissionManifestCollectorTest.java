package zw.ac.uz.emhare.coreidentity.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.mock.env.MockEnvironment;
import zw.ac.uz.emhare.common.security.permission.PermissionManifest;
import zw.ac.uz.emhare.common.security.permission.PermissionManifestScanner;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CapabilityManifestCommand;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPermissionGroup;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRiskLevel;

/**
 * A partial manifest must never be registered: Core would retire the service's capabilities that
 * are not yet annotated, removing access people already have.
 *
 * @author Tinashe K
 */
class PermissionManifestCollectorTest {

  private final PermissionManifestScanner scanner = mock(PermissionManifestScanner.class);
  private final DiscoveryClient discovery = mock(DiscoveryClient.class);
  private final AuthorizationGovernanceService governance =
      mock(AuthorizationGovernanceService.class);
  private final PermissionManifestCollector collector =
      new PermissionManifestCollector(scanner, discovery, governance, new MockEnvironment());

  @Test
  void skipsAnIncompleteManifest() {
    when(scanner.manifest()).thenReturn(manifest(false));
    when(discovery.getServices()).thenReturn(List.of());

    assertThat(collector.collectAll())
        .singleElement()
        .extracting(PermissionManifestCollector.CollectionResult::outcome)
        .isEqualTo("INCOMPLETE");
    verify(governance, never()).registerCapabilityManifest(any());
  }

  @Test
  void registersACompleteManifestWithItsRiskAndScope() {
    when(scanner.manifest()).thenReturn(manifest(true));
    when(discovery.getServices()).thenReturn(List.of("core-identity-service", "api-gateway"));

    assertThat(collector.collectAll())
        .singleElement()
        .extracting(PermissionManifestCollector.CollectionResult::outcome)
        .isEqualTo("REGISTERED");
    ArgumentCaptor<CapabilityManifestCommand> command =
        ArgumentCaptor.forClass(CapabilityManifestCommand.class);
    verify(governance).registerCapabilityManifest(command.capture());
    assertThat(command.getValue().serviceCode()).isEqualTo("FINANCE");
    assertThat(command.getValue().capabilities().getFirst().riskLevel())
        .isEqualTo(AuthorizationRiskLevel.ELEVATED);
    assertThat(command.getValue().capabilities().getFirst().groups())
        .containsExactly(
            new AuthorizationPermissionGroup("FINANCE_FEE_STRUCTURES", "Fee structures"));
  }

  private static PermissionManifest manifest(boolean complete) {
    return new PermissionManifest(
        "FINANCE",
        "scan-1",
        complete,
        List.of(
            new PermissionManifest.Permission(
                "FINANCE_FEE_STRUCTURE_CREATE",
                "Create fee structures",
                "Prepare draft fee structures.",
                "ELEVATED",
                Set.of("INSTITUTION"),
                List.of(
                    new PermissionManifest.Group("FINANCE_FEE_STRUCTURES", "Fee structures")))));
  }
}
