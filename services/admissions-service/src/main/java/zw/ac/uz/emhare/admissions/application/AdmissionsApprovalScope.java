package zw.ac.uz.emhare.admissions.application;

import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.common.approval.ApprovalTaskController;

/** Match Admissions decisions, which record the Core profile ID. @author Tinashe K */
@Component
final class AdmissionsApprovalScope implements ApprovalTaskController.Scope {
  private final CoreIdentityClient core;

  AdmissionsApprovalScope(CoreIdentityClient core) {
    this.core = core;
  }

  @Override
  public void bind(Authentication authentication, Map<String, Object> parameters) {
    var profile = core.syncCurrentUser(authentication);
    if (profile.user() == null
        || profile.user().id() == null
        || !"ACTIVE".equals(profile.user().status()))
      throw new AccessDeniedException("Active staff profile required.");
    var decisions = AdmissionDecisionScope.forProfile(profile);
    parameters.put("institutionDecisions", decisions.institution());
    parameters.put("decisionUnits", decisions.units().toArray(UUID[]::new));
    parameters.put("staff", profile.user().id());
    parameters.put("allUnits", profile.hasSystemWideAdmissionsAccess());
    parameters.put("units", FacultySelection.units(profile).toArray(UUID[]::new));
  }
}
