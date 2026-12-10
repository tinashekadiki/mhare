package zw.ac.uz.emhare.documentsreporting.handbook;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;
import zw.ac.uz.emhare.documentsreporting.handbook.api.controller.BusinessHelpController;
import zw.ac.uz.emhare.documentsreporting.integration.CoreIdentityClient;

/** Access and delivery contract for the protected handbook. @author Tinashe K */
class BusinessHelpLibraryTest {
  private final CoreIdentityClient core = mock(CoreIdentityClient.class);
  private final Authentication user = mock(Authentication.class);

  @Test
  void staffAccessUsesTheCoreProfileOfTheSignedInUser() {
    var http =
        mock(zw.ac.uz.emhare.documentsreporting.integration.http.CoreIdentityHttpService.class);
    var client = new CoreIdentityClient(http);
    var jwt =
        org.springframework.security.oauth2.jwt.Jwt.withTokenValue("training-token")
            .header("alg", "none")
            .subject("staff")
            .build();
    var authentication =
        new org.springframework.security.oauth2.server.resource.authentication
            .JwtAuthenticationToken(jwt);
    when(http.syncCurrentUser("Bearer training-token"))
        .thenReturn(
            new CoreIdentityClient.CoreCurrentUserProfile(null, java.util.List.of(), null, true),
            new CoreIdentityClient.CoreCurrentUserProfile(null, java.util.List.of(), null, false));
    assertTrue(client.canUseStaffHelp(authentication));
    assertFalse(client.canUseStaffHelp(authentication));
  }

  @Test
  void readsOnlyTheAuthorisedAudienceAndDoesNotCacheGuides() throws Exception {
    var library = new BusinessHelpLibrary(JsonMapper.builder().build(), core);
    var controller = new BusinessHelpController(library);
    var applicant = controller.read("applicant", "/catalogue.json", user);
    assertTrue(new String(applicant.getBody()).contains("Confidential references"));
    assertFalse(new String(applicant.getBody()).contains("Intakes and application routes"));
    assertTrue(applicant.getHeaders().getCacheControl().contains("no-store"));
    assertTrue(
        new String(controller.read("student", "/catalogue.json", user).getBody())
            .contains("My student record"));
    assertThrows(
        AccessDeniedException.class, () -> controller.read("staff", "/catalogue.json", user));
    assertThrows(
        AccessDeniedException.class,
        () -> controller.read("staff", "/intake-setup-guide/guide.pdf", user));
    assertTrue(
        new String(
                library.read("applicant", "/applicant-journey-guide/guide.html", user).contents())
            .contains("On this page"));
    assertTrue(
        new String(
                library.read("student", "/student-registration-guide/guide.html", user).contents())
            .contains("On this page"));
    assertThrows(
        ResponseStatusException.class,
        () -> library.read("applicant", "/access-guide/guide.html", user));
    when(core.canUseStaffHelp(user)).thenReturn(true);
    assertTrue(
        new String(controller.read("staff", "/catalogue.json", user).getBody())
            .contains("Intakes and application routes"));
    for (String file :
        new String[] {
          "intake-setup-guide/guide.html",
          "intake-setup-guide/guide.css",
          "intake-setup-guide/guide.pdf",
          "intake-setup-guide/images/09-large-catalogue.png",
          "illustrations/fee-search.jpg",
          "college-setup-guide/guide.html"
        }) {
      assertTrue(controller.read("staff", "/" + file, user).getBody().length > 100);
    }
    assertTrue(
        controller.read("applicant", "/illustrations/register.png", user).getBody().length > 100);
    for (String file :
        new String[] {
          "/intake-setup-guide/guide.html",
          "/illustrations/fee-search.jpg",
          "/other/guide.css",
          "/unknown.txt"
        }) {
      assertEquals(
          HttpStatus.NOT_FOUND,
          assertThrows(ResponseStatusException.class, () -> library.read("applicant", file, user))
              .getStatusCode());
    }
    for (String file :
        new String[] {"/intake-setup-guide/missing.png", "/intake-setup-guide/guide.txt"}) {
      assertThrows(ResponseStatusException.class, () -> library.read("staff", file, user));
    }
    assertThrows(
        ResponseStatusException.class, () -> library.read("unknown", "/catalogue.json", user));
  }
}
