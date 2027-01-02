package zw.ac.uz.emhare.admissions.reporting.api.controller;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.admissions.reporting.application.*;

/**
 * @author Tinashe K
 */
class AdmissionsRunControllerTest {
  @Test
  void scopesEveryReportIncludingStaffWithOnlyFacultyAssignments() throws Exception {
    var identity = mock(CoreIdentityClient.class);
    var renderer = mock(AdmissionsRunRenderer.class);
    var controller =
        new AdmissionsRunController(
            null, null, new AdmissionsReportCatalogueService(), renderer, identity);
    var review =
        new TestingAuthenticationToken("staff", null, "PERM_ADMISSIONS_APPLICATION_REVIEW");
    var cases = new TestingAuthenticationToken("staff", null, "PERM_ADMISSIONS_CASE_READ");
    var faculty =
        new TestingAuthenticationToken("staff", null, "PERM_ADMISSIONS_ACADEMIC_UNIT_RECOMMEND");
    var export =
        new TestingAuthenticationToken(
            "staff",
            null,
            "PERM_ADMISSIONS_CASE_READ",
            "PERM_ADMISSIONS_REPORT_EXPORT",
            "PERM_ADMISSIONS_REPORT_APPLICATION_DEMAND_READ");
    var reader =
        new TestingAuthenticationToken(
            "staff", null, "PERM_ADMISSIONS_REPORT_APPLICATION_DEMAND_READ");
    assertThat(controller.catalogue(review)).hasSize(11);
    assertThat(controller.catalogue(faculty)).containsOnlyKeys("selection");
    assertThat(controller.catalogue(cases)).containsOnlyKeys("selection");
    assertThat(controller.catalogue(export))
        .containsOnlyKeys("selection", "outcomes", "APPLICATION_DEMAND");
    assertThat(controller.catalogue(reader)).isEmpty();
    var user = mock(CoreIdentityClient.CoreCurrentUserProfile.class);
    var id = UUID.randomUUID();
    when(identity.syncCurrentUser(faculty)).thenReturn(user);
    when(user.academicUnitScopes(anyString())).thenReturn(List.of(id));
    assertThat(controller.subject(faculty, "selection")).contains(id.toString());
    when(user.authorizationAccess())
        .thenReturn(mock(CoreIdentityClient.AuthorizationAccessSummary.class));
    assertThat(controller.subject(faculty, "selection")).contains("/0/");
    assertThat(controller.subject(review, "outcomes")).isEqualTo("staff");
    java.util.function.IntConsumer progress = ignored -> {};
    controller.render(id, review, "outcomes", Map.of(), progress);
    verify(renderer).render(id, review, "outcomes", Map.of(), progress);
  }
}
