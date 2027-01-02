package zw.ac.uz.emhare.admissions.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.admissions.integration.http.StudentRecordsReportingHttpService;
import zw.ac.uz.emhare.common.security.permission.PortalAccessGuard;

/** Recheck the authenticated learner before committing an admissions decision. @author Tinashe K */
@Component
public record AdmissionEligibility(
    PortalAccessGuard access, StudentRecordsReportingHttpService records) {
  public boolean canApply(Authentication authentication) {
    return switch (access.portal(authentication)) {
      case "APPLICANT" ->
          authentication.getAuthorities().stream()
              .anyMatch(
                  authority ->
                      "PERM_ADMISSIONS_APPLICATION_APPLY".equals(authority.getAuthority()));
      case "STUDENT" -> {
        var token = ((JwtAuthenticationToken) authentication).getToken().getTokenValue();
        var result = records.furtherStudy("Bearer " + token);
        yield result != null && result.eligible();
      }
      default -> false;
    };
  }
}
