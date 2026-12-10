package zw.ac.uz.emhare.admissions.api.controller;

import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.admissions.integration.FinanceCatalogueClient;
import zw.ac.uz.emhare.admissions.integration.FinanceCatalogueClient.ApplicationFeeStructureOption;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;

/**
 * Application fee structures that admissions staff may link to an application type. Admissions
 * reads them from Finance, so staff who configure application types do not need Finance
 * permissions.
 *
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "ADMISSIONS_APPLICATION_FEES", name = "Application fees")
@RequestMapping("/api/admissions/application-fee-structures")
public class ApplicationFeeStructureOptionsController {

  private final FinanceCatalogueClient financeCatalogueClient;

  public ApplicationFeeStructureOptionsController(FinanceCatalogueClient financeCatalogueClient) {
    this.financeCatalogueClient = financeCatalogueClient;
  }

  @org.springframework.security.access.prepost.PreAuthorize(
      "hasAnyAuthority('PERM_ADMISSIONS_SETUP_MANAGE', 'PERM_ACADEMIC_SETUP_INTAKE_OPEN')")
  @zw.ac.uz.emhare.common.security.permission.DeclaresPermissions({
    "ADMISSIONS_SETUP_MANAGE",
    "ACADEMIC_SETUP_INTAKE_OPEN"
  })
  @GetMapping
  public Map<String, java.util.List<ApplicationFeeStructureOption>> applicationFeeStructures(
      Authentication authentication) {
    return Map.of(
        "structures",
        financeCatalogueClient.applicationFeeStructureOptions(authorization(authentication)));
  }

  private String authorization(Authentication authentication) {
    if (authentication instanceof JwtAuthenticationToken jwtAuthenticationToken) {
      return "Bearer " + jwtAuthenticationToken.getToken().getTokenValue();
    }
    throw new IllegalStateException(
        "JWT authentication is required to read Finance fee structures.");
  }
}
