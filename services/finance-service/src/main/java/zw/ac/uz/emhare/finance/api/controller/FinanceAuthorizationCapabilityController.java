package zw.ac.uz.emhare.finance.api.controller;

import java.util.List;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Service-owned Finance semantic-capability manifest. @author Tinashe K */
@RestController
@RequestMapping("/api/finance/authorization")
public class FinanceAuthorizationCapabilityController {
  @GetMapping("/capability-manifest")
  @PreAuthorize("@financeRbac.has(authentication, 'CORE_AUTHORIZATION_SYNC')")
  public CapabilityManifest manifest() {
    return new CapabilityManifest(
        "FINANCE",
        "2026.09.02",
        List.of(
            capability(
                "FINANCE_CLEARANCE_POLICY_READ",
                "Read clearance policies",
                "Inspect effective registration-clearance thresholds.",
                "STANDARD"),
            capability(
                "FINANCE_CLEARANCE_POLICY_MANAGE",
                "Manage clearance policies",
                "Prepare effective-dated registration-clearance thresholds in USD.",
                "ELEVATED"),
            capability(
                "FINANCE_CLEARANCE_POLICY_APPROVE",
                "Approve clearance policies",
                "Independently activate or retire registration-clearance thresholds.",
                "CRITICAL")));
  }

  private Capability capability(String code, String name, String description, String risk) {
    return new Capability(code, name, description, risk, Set.of("INSTITUTION"));
  }

  public record CapabilityManifest(
      String serviceCode, String manifestVersion, List<Capability> capabilities) {}

  public record Capability(
      String code,
      String name,
      String description,
      String riskLevel,
      Set<String> allowedScopeTypes) {}
}
