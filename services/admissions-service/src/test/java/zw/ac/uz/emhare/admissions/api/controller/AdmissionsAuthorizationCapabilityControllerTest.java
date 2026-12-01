package zw.ac.uz.emhare.admissions.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Admissions capability-manifest contract. @author Tinashe K */
class AdmissionsAuthorizationCapabilityControllerTest {

  @Test
  void publishesStableSemanticCapabilitiesWithExplicitRiskAndScope() {
    AdmissionsAuthorizationCapabilityController.CapabilityManifest manifest =
        new AdmissionsAuthorizationCapabilityController().capabilityManifest();

    Map<String, AdmissionsAuthorizationCapabilityController.Capability> capabilities =
        manifest.capabilities().stream()
            .collect(
                Collectors.toMap(
                    AdmissionsAuthorizationCapabilityController.Capability::code,
                    Function.identity()));

    assertThat(manifest.serviceCode()).isEqualTo("ADMISSIONS");
    assertThat(manifest.manifestVersion()).isEqualTo("2026.09.01");
    assertThat(capabilities).hasSize(13);
    assertThat(capabilities.get("ADMISSIONS_APPLICATION_APPLY").allowedScopeTypes())
        .containsExactly("SELF");
    assertThat(capabilities.get("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND").allowedScopeTypes())
        .containsExactly("ACADEMIC_UNIT");
    assertThat(capabilities.get("ADMISSIONS_SELECTION_APPROVE").riskLevel()).isEqualTo("CRITICAL");
    assertThat(capabilities.values())
        .allSatisfy(
            capability -> {
              assertThat(capability.name()).isNotBlank();
              assertThat(capability.description()).isNotBlank();
              assertThat(capability.allowedScopeTypes()).hasSize(1);
            });
  }
}
