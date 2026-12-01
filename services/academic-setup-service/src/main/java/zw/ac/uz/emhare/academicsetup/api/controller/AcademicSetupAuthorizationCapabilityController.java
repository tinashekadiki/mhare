package zw.ac.uz.emhare.academicsetup.api.controller;

import java.util.List;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Code-owned Academic Setup semantic-capability manifest. @author Tinashe K */
@RestController
@RequestMapping("/api/academic/authorization")
public class AcademicSetupAuthorizationCapabilityController {
  @GetMapping("/capability-manifest")
  @PreAuthorize("@academicSetupRbac.has(authentication, 'CORE_AUTHORIZATION_SYNC')")
  public CapabilityManifest capabilityManifest() {
    return new CapabilityManifest(
        "ACADEMIC_SETUP",
        "2026.09.02",
        List.of(
            capability(
                "ACADEMIC_REGISTRATION_RULE_READ",
                "Read academic registration rules",
                "Inspect prerequisites, corequisites, timetable slots, and Module capacity.",
                "STANDARD"),
            capability(
                "ACADEMIC_REGISTRATION_RULE_MANAGE",
                "Manage academic registration rules",
                "Create draft registration requirements and Module offering policies.",
                "ELEVATED"),
            capability(
                "ACADEMIC_REGISTRATION_RULE_APPROVE",
                "Approve academic registration rules",
                "Independently activate registration requirements and Module offering policies.",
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
