package zw.ac.uz.emhare.admissions.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import zw.ac.uz.emhare.admissions.integration.http.StudentRecordsReportingHttpService;
import zw.ac.uz.emhare.common.security.permission.PortalAccessGuard;

/**
 * @author Tinashe K
 */
class AdmissionEligibilityTest {
  @Test
  void onlyPersonalAccountsMayApplyAndRegistryMustConfirmFurtherStudy() {
    var portal = mock(PortalAccessGuard.class);
    var records = mock(StudentRecordsReportingHttpService.class);
    var policy = new AdmissionEligibility(portal, records);
    var jwt = Jwt.withTokenValue("self").header("alg", "none").subject("self").build();
    var caller =
        new JwtAuthenticationToken(
            jwt, List.of(new SimpleGrantedAuthority("PERM_ADMISSIONS_APPLICATION_APPLY")));
    when(portal.portal(caller)).thenReturn("ADMIN", "APPLICANT", "STUDENT");
    assertFalse(policy.canApply(caller));
    assertTrue(policy.canApply(caller));
    verifyNoInteractions(records);
    when(records.furtherStudy("Bearer self"))
        .thenReturn(
            null,
            new StudentRecordsReportingHttpService.Eligibility(false),
            new StudentRecordsReportingHttpService.Eligibility(true));
    assertFalse(policy.canApply(caller));
    assertFalse(policy.canApply(caller));
    assertTrue(policy.canApply(caller));
  }
}
