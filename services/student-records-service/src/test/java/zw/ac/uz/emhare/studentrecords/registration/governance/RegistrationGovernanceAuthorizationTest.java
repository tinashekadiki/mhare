package zw.ac.uz.emhare.studentrecords.registration.governance;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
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
import zw.ac.uz.emhare.studentrecords.registration.governance.api.controller.RegistrationGovernanceController;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationGovernanceRequests.CreateWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationGovernanceRequests.GovernanceDecision;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationGovernanceRequests.RequestOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationOverrideSummary;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationWindowSummary;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverrideScopeType;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowType;
import zw.ac.uz.emhare.studentrecords.security.StudentRecordsRbacGuard;

/** Proves dynamic maker-checker capabilities are independently intercepted. @author Tinashe K */
@SpringJUnitConfig(RegistrationGovernanceAuthorizationTest.SecurityConfiguration.class)
class RegistrationGovernanceAuthorizationTest {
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
    RegistrationWindowAdministrationService windowService() {
      return mock(RegistrationWindowAdministrationService.class);
    }

    @Bean
    RegistrationOverrideService overrideService() {
      return mock(RegistrationOverrideService.class);
    }

    @Bean("studentRecordsRbac")
    StudentRecordsRbacGuard rbac() {
      return mock(StudentRecordsRbacGuard.class);
    }

    @Bean
    RegistrationGovernanceController controller(
        RegistrationWindowAdministrationService windowService,
        RegistrationOverrideService overrideService) {
      return new RegistrationGovernanceController(
          windowService, overrideService, new EmhareCurrentUserResolver());
    }
  }

  @Autowired private RegistrationGovernanceController controller;
  @Autowired private RegistrationWindowAdministrationService windowService;
  @Autowired private RegistrationOverrideService overrideService;
  @Autowired private StudentRecordsRbacGuard rbac;
  private final UUID actorUserId = UUID.randomUUID();
  private final UUID recordId = UUID.randomUUID();
  private JwtAuthenticationToken authentication;

  @BeforeEach
  void resetBoundaries() {
    reset(windowService, overrideService, rbac);
  }

  @AfterEach
  void clearSecurity() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void customWindowMakerCanCreateButCannotActivate() {
    authenticate("custom-window-maker", "STUDENT_RECORDS_REGISTRATION_WINDOW_MANAGE");
    CreateWindow command = windowCommand();
    RegistrationWindowSummary summary = mock(RegistrationWindowSummary.class);
    when(summary.id()).thenReturn(recordId);
    when(windowService.create(command, actorUserId)).thenReturn(summary);

    controller.createWindow(authentication, command);

    verify(windowService).create(command, actorUserId);
    assertThrows(
        AccessDeniedException.class,
        () ->
            controller.activateWindow(
                authentication, recordId, new GovernanceDecision(0, "Reviewed")));
  }

  @Test
  void customWindowApproverCanActivateButCannotCreate() {
    authenticate("custom-window-approver", "STUDENT_RECORDS_REGISTRATION_WINDOW_APPROVE");

    controller.activateWindow(
        authentication, recordId, new GovernanceDecision(2, "Policy evidence verified."));

    verify(windowService).activate(recordId, 2, "Policy evidence verified.", actorUserId);
    assertThrows(
        AccessDeniedException.class,
        () -> controller.createWindow(authentication, windowCommand()));
  }

  @Test
  void overrideRequesterAndApproverCapabilitiesRemainSeparate() {
    RequestOverride command = overrideCommand();
    authenticate("custom-override-requester", "STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST");
    RegistrationOverrideSummary created = mock(RegistrationOverrideSummary.class);
    when(created.id()).thenReturn(recordId);
    when(overrideService.request(command, actorUserId)).thenReturn(created);
    controller.requestOverride(authentication, command);
    verify(overrideService).request(command, actorUserId);
    assertThrows(
        AccessDeniedException.class,
        () ->
            controller.approveOverride(
                authentication, recordId, new GovernanceDecision(0, "Evidence verified")));

    reset(overrideService, rbac);
    authenticate("custom-override-approver", "STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE");
    controller.approveOverride(
        authentication, recordId, new GovernanceDecision(0, "Evidence verified"));
    verify(overrideService).approve(recordId, 0, "Evidence verified", actorUserId);
  }

  @Test
  void realmRoleWithoutSemanticCapabilityCannotReachGovernanceServices() {
    authenticate("registry-officer");

    assertThrows(
        AccessDeniedException.class,
        () -> controller.createWindow(authentication, windowCommand()));

    verifyNoInteractions(windowService, overrideService);
  }

  private CreateWindow windowCommand() {
    return new CreateWindow(
        "2026-NORMAL",
        "Normal registration",
        UUID.randomUUID(),
        RegistrationWindowType.NORMAL,
        Instant.parse("2026-08-01T00:00:00Z"),
        Instant.parse("2026-09-30T00:00:00Z"),
        null,
        null,
        null,
        null,
        null,
        3,
        6,
        null,
        null,
        "{}");
  }

  private RequestOverride overrideCommand() {
    return new RequestOverride(
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        "REGISTRATION_WINDOW",
        null,
        RegistrationOverrideScopeType.REGISTRATION,
        null,
        Instant.parse("2026-08-30T00:00:00Z"),
        Instant.parse("2026-09-30T00:00:00Z"),
        1,
        "Exceptional access requested.",
        "{}");
  }

  private void authenticate(String role, String... capabilities) {
    Jwt jwt =
        Jwt.withTokenValue("test-token")
            .header("alg", "none")
            .subject(UUID.randomUUID().toString())
            .claim("emhare_user_id", actorUserId.toString())
            .build();
    List<SimpleGrantedAuthority> authorities =
        new java.util.ArrayList<>(List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    for (String capability : capabilities) {
      authorities.add(new SimpleGrantedAuthority("PERM_" + capability));
    }
    authentication = new JwtAuthenticationToken(jwt, authorities);
    for (String capability : capabilities) {
      when(rbac.has(any(), eq(capability))).thenReturn(true);
    }
    SecurityContextHolder.getContext().setAuthentication(authentication);
  }
}
