package zw.ac.uz.emhare.academicsetup.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * @author Tinashe K
 */
class AcademicSetupAuthorizationCapabilityControllerTest {
  @Test
  void publishesComposableRegistrationRuleCapabilities() {
    var manifest = new AcademicSetupAuthorizationCapabilityController().capabilityManifest();
    assertThat(manifest.serviceCode()).isEqualTo("ACADEMIC_SETUP");
    assertThat(manifest.capabilities())
        .extracting(AcademicSetupAuthorizationCapabilityController.Capability::code)
        .containsExactly(
            "ACADEMIC_REGISTRATION_RULE_READ",
            "ACADEMIC_REGISTRATION_RULE_MANAGE",
            "ACADEMIC_REGISTRATION_RULE_APPROVE");
  }
}
