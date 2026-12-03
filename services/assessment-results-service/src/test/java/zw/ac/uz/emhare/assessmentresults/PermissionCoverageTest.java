package zw.ac.uz.emhare.assessmentresults;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.common.security.permission.PermissionCoverageInspector;

/**
 * ADR-0023: every endpoint declares its assignable permission (or why it needs none), and every
 * controller with an assignable permission names the group it is assigned from.
 *
 * @author Tinashe K
 */
class PermissionCoverageTest {

  @Test
  void everyEndpointDeclaresItsPermission() {
    assertThat(
            PermissionCoverageInspector.violations(
                "zw.ac.uz.emhare.assessmentresults", "ASSESSMENT_RESULTS"))
        .isEmpty();
  }
}
