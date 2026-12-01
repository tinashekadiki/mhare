package zw.ac.uz.emhare.admissions.api.controller;

import java.util.List;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Code-owned Admissions semantic-capability manifest for Core aggregation. @author Tinashe K */
@RestController
@RequestMapping("/api/admissions/authorization")
public class AdmissionsAuthorizationCapabilityController {

  @GetMapping("/capability-manifest")
  @PreAuthorize("@admissionsRbac.has(authentication, 'CORE_AUTHORIZATION_SYNC')")
  public CapabilityManifest capabilityManifest() {
    return new CapabilityManifest(
        "ADMISSIONS",
        "2026.09.01",
        List.of(
            capability(
                "ADMISSIONS_APPLICATION_APPLY",
                "Apply for admission",
                "Create and maintain an applicant-owned application.",
                "STANDARD",
                "SELF"),
            capability(
                "ADMISSIONS_APPLICATION_REVIEW",
                "Review applications",
                "Inspect and progress submitted applications across Admissions.",
                "ELEVATED",
                "INSTITUTION"),
            capability(
                "ADMISSIONS_SETUP_MANAGE",
                "Manage admissions setup",
                "Maintain intakes, application types, requirements, and quotas.",
                "ELEVATED",
                "INSTITUTION"),
            capability(
                "ADMISSIONS_PAYMENT_OVERRIDE",
                "Override application fee gate",
                "Record an authorised fee waiver or payment override.",
                "CRITICAL",
                "INSTITUTION"),
            capability(
                "ADMISSIONS_APPLICATION_CONFIRM",
                "Confirm applications",
                "Confirm evidence, payment, and completeness for submitted applications.",
                "ELEVATED",
                "INSTITUTION"),
            capability(
                "ADMISSIONS_ELIGIBILITY_REVIEW",
                "Resolve admissions eligibility",
                "Recalculate and manually resolve evidenced eligibility exceptions.",
                "ELEVATED",
                "INSTITUTION"),
            capability(
                "ADMISSIONS_ACADEMIC_REVIEW_RELEASE",
                "Release academic reviews",
                "Release eligible programme choices to the resolved academic unit.",
                "ELEVATED",
                "INSTITUTION"),
            capability(
                "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
                "Record academic-unit recommendations",
                "Claim and recommend applications only for the bound academic unit.",
                "ELEVATED",
                "ACADEMIC_UNIT"),
            capability(
                "ADMISSIONS_SELECTION_APPROVE",
                "Approve admissions selections",
                "Approve, return, or override academic recommendations.",
                "CRITICAL",
                "INSTITUTION"),
            capability(
                "ADMISSIONS_DECISION_MAKE",
                "Make admission decisions",
                "Record final admission or rejection decisions and routing outcomes.",
                "CRITICAL",
                "INSTITUTION"),
            capability(
                "ADMISSIONS_OFFER_MANAGE",
                "Manage admission offers",
                "Prepare and maintain governed admission offers.",
                "ELEVATED",
                "INSTITUTION"),
            capability(
                "ADMISSIONS_OFFER_APPROVE",
                "Approve admission offers",
                "Approve official admission offers after document generation.",
                "CRITICAL",
                "INSTITUTION"),
            capability(
                "ADMISSIONS_OFFER_DISPATCH",
                "Dispatch admission offers",
                "Dispatch approved offers and retain delivery evidence.",
                "ELEVATED",
                "INSTITUTION")));
  }

  private Capability capability(
      String code, String name, String description, String riskLevel, String scopeType) {
    return new Capability(code, name, description, riskLevel, Set.of(scopeType));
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
