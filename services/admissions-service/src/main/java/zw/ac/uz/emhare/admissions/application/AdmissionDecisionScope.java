package zw.ac.uz.emhare.admissions.application;

import java.util.List;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import zw.ac.uz.emhare.admissions.domain.model.AcademicReview;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.AuthorizationGrantSummary;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;

/**
 * Decision grants are independent of the units a staff member can recommend for. @author Tinashe K
 */
record AdmissionDecisionScope(boolean institution, List<UUID> units) {
  private static final String DECIDE = "ADMISSIONS_DECISION_MAKE";

  static AdmissionDecisionScope forProfile(CoreCurrentUserProfile profile) {
    if (profile.user() == null
        || profile.user().id() == null
        || !"ACTIVE".equals(profile.user().status())
        || !profile.hasEffectivePermission(DECIDE)) {
      return new AdmissionDecisionScope(false, List.of());
    }
    var access = profile.authorizationAccess();
    if (access != null && access.grants() == null)
      return new AdmissionDecisionScope(false, List.of());
    var grants =
        access == null
            ? List.<AuthorizationGrantSummary>of()
            : access.grants().stream()
                .filter(grant -> DECIDE.equals(grant.capabilityCode()))
                .toList();
    // Legacy decision permissions predate scoped grants and are institution-wide.
    boolean institution =
        profile.hasSystemWideAdmissionsAccess()
            || grants.isEmpty()
            || grants.stream().anyMatch(grant -> "INSTITUTION".equals(grant.scopeType()));
    return new AdmissionDecisionScope(institution, profile.academicUnitScopes(DECIDE));
  }

  boolean allows(AcademicReview review) {
    return institution
        || (!units.isEmpty()
            && (units.contains(review.getRecommendationAcademicUnitId())
                || FacultySelection.path(review).stream()
                    .anyMatch(unit -> units.contains(unit.id()))));
  }

  void require(AcademicReview review) {
    if (!allows(review)) {
      throw new AccessDeniedException("You cannot decide admission for this programme.");
    }
  }
}
