package zw.ac.uz.emhare.studentrecords.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * @author Tinashe K
 */
class StudentRecordsAuthorizationCapabilityControllerTest {

  @Test
  void publishesStableInstitutionScopedBusinessCapabilities() {
    var manifest = new StudentRecordsAuthorizationCapabilityController().capabilityManifest();
    var capabilities =
        manifest.capabilities().stream()
            .collect(
                Collectors.toMap(
                    StudentRecordsAuthorizationCapabilityController.Capability::code,
                    Function.identity()));

    assertThat(manifest.serviceCode()).isEqualTo("STUDENT_RECORDS");
    assertThat(capabilities)
        .containsKeys(
            "STUDENT_RECORDS_PROFILE_READ",
            "STUDENT_RECORDS_LIFECYCLE_REQUEST",
            "STUDENT_RECORDS_LIFECYCLE_APPROVE",
            "STUDENT_RECORDS_CONVERSION_MANAGE",
            "STUDENT_RECORDS_REGISTRATION_MANAGE");
    assertThat(capabilities.get("STUDENT_RECORDS_LIFECYCLE_APPROVE").riskLevel())
        .isEqualTo("CRITICAL");
    assertThat(capabilities.get("STUDENT_RECORDS_PROFILE_READ").allowedScopeTypes())
        .containsExactly("INSTITUTION");
  }
}
