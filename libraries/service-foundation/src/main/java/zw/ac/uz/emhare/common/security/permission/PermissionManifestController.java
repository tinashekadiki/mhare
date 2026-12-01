package zw.ac.uz.emhare.common.security.permission;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves this service's permission manifest to Core Identity, which collects every service's
 * manifest into the assignable catalogue. Not routed by the gateway; Core calls services directly.
 *
 * @author Tinashe K
 */
@RestController
public class PermissionManifestController {

  public static final String PATH = "/internal/authorization/permission-manifest";

  private final PermissionManifestScanner scanner;

  public PermissionManifestController(PermissionManifestScanner scanner) {
    this.scanner = scanner;
  }

  @GetMapping(PATH)
  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint("Lists permission codes only; Core Identity collects it with its service token.")
  public PermissionManifest manifest() {
    return scanner.manifest();
  }
}
