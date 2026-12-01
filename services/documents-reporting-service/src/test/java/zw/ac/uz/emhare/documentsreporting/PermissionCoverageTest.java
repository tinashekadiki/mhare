package zw.ac.uz.emhare.documentsreporting;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.common.security.permission.PermissionCoverageInspector;

/**
 * ADR-0023: every endpoint declares its assignable permission (or why it needs none), so a new
 * endpoint cannot ship without one.
 *
 * @author Tinashe K
 */
class PermissionCoverageTest {

  @Test
  void everyEndpointDeclaresItsPermission() {
    assertThat(PermissionCoverageInspector.violations("zw.ac.uz.emhare.documentsreporting"))
        .isEmpty();
  }
}
