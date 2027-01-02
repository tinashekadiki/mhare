package zw.ac.uz.emhare.studentrecords.identitycard;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PortalAccessGuard;
import zw.ac.uz.emhare.studentrecords.identitycard.api.controller.StudentIdentityCardController;
import zw.ac.uz.emhare.studentrecords.integration.CoreIdentityClient;
import zw.ac.uz.emhare.studentrecords.security.StudentRecordsRbacGuard;

/** Proves student ownership and dynamic staff capability interception. @author Tinashe K */
@SpringJUnitConfig(StudentIdentityCardAuthorizationTest.SecurityConfiguration.class)
class StudentIdentityCardAuthorizationTest {
  @Configuration
  @EnableMethodSecurity
  static class SecurityConfiguration {
    /** ADR-0023: lets @RequiresPermission's {value} resolve in this test context. */
    @Bean
    static org.springframework.security.core.annotation.AnnotationTemplateExpressionDefaults
        templateDefaults() {
      return new org.springframework.security.core.annotation
          .AnnotationTemplateExpressionDefaults();
    }

    @Bean
    StudentIdentityCardService cardService() {
      return mock(StudentIdentityCardService.class);
    }

    @Bean
    CoreIdentityClient identityClient() {
      return mock(CoreIdentityClient.class);
    }

    @Bean
    PortalAccessGuard portalAccessGuard() {
      return org.mockito.Mockito.spy(
          new PortalAccessGuard(() -> java.net.URI.create("http://core")));
    }

    @Bean("studentRecordsRbac")
    StudentRecordsRbacGuard studentRecordsRbacGuard() {
      return mock(StudentRecordsRbacGuard.class);
    }

    @Bean
    StudentIdentityCardController cardController(
        StudentIdentityCardService service, CoreIdentityClient identityClient) {
      return new StudentIdentityCardController(
          service, identityClient, new EmhareCurrentUserResolver());
    }
  }

  @Autowired private PortalAccessGuard portal;
  @Autowired private StudentIdentityCardController controller;
  @Autowired private StudentIdentityCardService service;
  @Autowired private CoreIdentityClient identityClient;
  @Autowired private StudentRecordsRbacGuard rbac;
  private final UUID localUserId = UUID.randomUUID();
  private final UUID cardId = UUID.randomUUID();
  private JwtAuthenticationToken authentication;

  @BeforeEach
  void resetBoundaries() {
    reset(service, identityClient, rbac);
  }

  @AfterEach
  void clearSecurityContext() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void studentUsesSynchronizedOwnershipForSelfServiceCardActions() {
    authenticate("student", false);
    when(identityClient.syncCurrentUserId(authentication)).thenReturn(localUserId);

    controller.requestMine(
        authentication, new StudentIdentityCardController.IdentityCardRequest("First issue"));

    verify(service).requestForUser(localUserId, "First issue");
  }

  @Test
  void dynamicallyAuthorisedStaffCanCancelAndRecordReprintEvidence() {
    authenticate("custom-card-officer", true);
    var request = new StudentIdentityCardController.IdentityCardRequest("Evidence checked");

    controller.cancel(authentication, cardId, request);
    controller.reprint(authentication, cardId, request);

    verify(service).cancel(cardId, "Evidence checked", localUserId);
    verify(service).recordReprint(cardId, "Evidence checked", localUserId);
  }

  @Test
  void realmRoleWithoutTheDynamicCapabilityCannotManageCards() {
    authenticate("registry-officer", false);
    assertThrows(
        AccessDeniedException.class,
        () ->
            controller.cancel(
                authentication,
                cardId,
                new StudentIdentityCardController.IdentityCardRequest("Evidence checked")));
    verifyNoInteractions(service, identityClient);
  }

  private void authenticate(String role, boolean managesCards) {
    Jwt jwt =
        Jwt.withTokenValue("test-token")
            .header("alg", "none")
            .subject(UUID.randomUUID().toString())
            .claim("emhare_user_id", localUserId.toString())
            .build();
    authentication =
        new JwtAuthenticationToken(
            jwt,
            managesCards
                ? List.of(
                    new SimpleGrantedAuthority("ROLE_" + role),
                    new SimpleGrantedAuthority("PERM_STUDENT_RECORDS_ID_CARD_MANAGE"))
                : List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    org.mockito.Mockito.doReturn(role.equals("student") ? "STUDENT" : "ADMIN")
        .when(portal)
        .portal(authentication);
    when(rbac.has(any(), eq("STUDENT_RECORDS_ID_CARD_MANAGE"))).thenReturn(managesCards);
    SecurityContextHolder.getContext().setAuthentication(authentication);
  }
}
