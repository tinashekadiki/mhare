package zw.ac.uz.emhare.common.security.permission;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import java.net.URI;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.annotation.AnnotationTemplateExpressionDefaults;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * @author Tinashe K
 */
@SpringJUnitConfig(PortalAccessGuardTest.Config.class)
class PortalAccessGuardTest {
  @Configuration
  @EnableMethodSecurity
  static class Config {
    @Bean
    static AnnotationTemplateExpressionDefaults templateDefaults() {
      return new AnnotationTemplateExpressionDefaults();
    }

    private final RestClient.Builder builder = RestClient.builder();

    @Bean
    MockRestServiceServer server() {
      return MockRestServiceServer.bindTo(builder).build();
    }

    @Bean
    PortalAccessGuard portalAccessGuard(MockRestServiceServer server) {
      return new PortalAccessGuard(() -> URI.create("http://core"), builder);
    }

    @Bean
    Workspace workspace() {
      return new Workspace();
    }
  }

  static class Workspace {
    @SelfServiceEndpoint
    public void admissions() {}

    @SelfServiceEndpoint("STUDENT")
    public void student() {}
  }

  @Autowired Workspace workspace;
  @Autowired PortalAccessGuard guard;
  @Autowired MockRestServiceServer server;

  @AfterEach
  void cleanup() {
    SecurityContextHolder.clearContext();
    server.reset();
  }

  @Test
  void missingPortalOrUnavailableIdentityCannotGrantAccess() {
    var jwt = Jwt.withTokenValue("stale").header("alg", "none").subject("learner").build();
    var caller = new JwtAuthenticationToken(jwt);
    server.expect(requestTo("http://core/api/core/me")).andRespond(withNoContent());
    server
        .expect(requestTo("http://core/api/core/me"))
        .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
    server.expect(requestTo("http://core/api/core/me")).andRespond(withServerError());
    assertFalse(guard.permits(caller, "STUDENT"));
    assertFalse(guard.permits(caller, "ADMISSIONS"));
    assertThrows(
        zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException.class,
        () -> guard.permits(caller, "ADMISSIONS"));
    server.verify();
  }

  @Test
  void currentPortalOverridesStaleTokenAndStaffPermissions() {
    var jwt = Jwt.withTokenValue("unchanged").header("alg", "none").subject("learner").build();
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    for (String portal :
        new String[] {
          "APPLICANT", "APPLICANT", "STUDENT", "STUDENT", "ADMIN", "ADMIN", "NONE", "NONE"
        }) {
      server
          .expect(requestTo("http://core/api/core/me"))
          .andExpect(header("Authorization", "Bearer unchanged"))
          .andRespond(
              withSuccess(
                  "{\"portalAccess\":\"" + portal + "\",\"user\":{}}", MediaType.APPLICATION_JSON));
    }
    workspace.admissions();
    assertThrows(AccessDeniedException.class, workspace::student);
    workspace.student();
    workspace.admissions();
    for (int i = 0; i < 2; i++) {
      assertThrows(AccessDeniedException.class, workspace::student);
      assertThrows(AccessDeniedException.class, workspace::admissions);
    }
    server.verify();
    assertFalse(guard.permits(null, "unknown"));
  }
}
