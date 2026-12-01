package zw.ac.uz.emhare.documentsreporting.api.controller;

import java.util.List;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Code-owned Documents and Reporting capability manifest. @author Tinashe K */
@RestController
@RequestMapping("/api/documents/authorization")
public class DocumentsAuthorizationCapabilityController {

  @GetMapping("/capability-manifest")
  @PreAuthorize("@documentsRbac.has(authentication, 'CORE_AUTHORIZATION_SYNC')")
  public CapabilityManifest capabilityManifest() {
    return new CapabilityManifest(
        "DOCUMENTS_REPORTING",
        "2026.09.02",
        List.of(
            capability(
                "DOCUMENTS_OFFICIAL_READ",
                "Read official documents",
                "List and open stored official documents, including identity cards.",
                "ELEVATED"),
            capability(
                "DOCUMENTS_OFFICIAL_MANAGE",
                "Manage official documents",
                "Retry failed official-document generation and exports.",
                "CRITICAL")));
  }

  private Capability capability(String code, String name, String description, String riskLevel) {
    return new Capability(code, name, description, riskLevel, Set.of("INSTITUTION"));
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
