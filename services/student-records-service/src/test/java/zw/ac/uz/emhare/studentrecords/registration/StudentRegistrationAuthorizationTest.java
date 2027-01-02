package zw.ac.uz.emhare.studentrecords.registration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import jakarta.validation.Validation;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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
import org.springframework.web.server.ResponseStatusException;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PortalAccessGuard;
import zw.ac.uz.emhare.studentrecords.integration.CoreIdentityClient;
import zw.ac.uz.emhare.studentrecords.registration.api.controller.StudentRegistrationController;
import zw.ac.uz.emhare.studentrecords.registration.api.model.RegistrationRequests.*;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationType;
import zw.ac.uz.emhare.studentrecords.security.StudentRecordsRbacGuard;

/**
 * Actual method-security interception with mocked service boundaries; not an HTTP test. @author
 * Tinashe K
 */
@SpringJUnitConfig(StudentRegistrationAuthorizationTest.SecurityConfiguration.class)
class StudentRegistrationAuthorizationTest {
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
    StudentRegistrationService registrationService() {
      return mock(StudentRegistrationService.class);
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
    StudentOperationsRegister register() {
      return mock(StudentOperationsRegister.class);
    }

    @Bean
    StudentRegistrationController registrationController(
        StudentRegistrationService service,
        CoreIdentityClient identity,
        StudentOperationsRegister register) {
      return new StudentRegistrationController(
          service, new EmhareCurrentUserResolver(), identity, register);
    }
  }

  @Autowired private PortalAccessGuard portal;
  @Autowired private StudentRegistrationController controller;
  @Autowired private StudentRegistrationService service;
  @Autowired private StudentOperationsRegister register;
  @Autowired private CoreIdentityClient identity;
  @Autowired private StudentRecordsRbacGuard rbac;
  private final UUID localUser = UUID.randomUUID(), registrationId = UUID.randomUUID();
  private JwtAuthenticationToken authentication;

  @BeforeEach
  void resetBoundaries() {
    reset(service, identity, rbac, register);
  }

  @AfterEach
  void clearSecurityContext() {
    SecurityContextHolder.clearContext();
  }

  @ParameterizedTest
  @ValueSource(strings = {"system-admin", "registry-officer", "academic-admin"})
  void staffRegisterAllowsAuthorisedAcademicAndRegistryReaders(String role) {
    authenticate(role);
    controller.list(0, 25, Map.of());
    verify(register).registrations(null, "ALL", 0, 25, Map.of());
  }

  @ParameterizedTest
  @ValueSource(strings = {"student", "finance-officer", "applicant"})
  void nonStaffCannotReadTheWholeRegistrationRegister(String role) {
    authenticate(role);
    assertThrows(AccessDeniedException.class, () -> controller.list(0, 25, Map.of()));
    verifyNoInteractions(service, identity);
  }

  @ParameterizedTest
  @CsvSource({
    "system-admin,submit",
    "registry-officer,submit",
    "system-admin,reject",
    "registry-officer,reject",
    "academic-admin,reject"
  })
  void permittedDecisionsResolveAuditIdentityAndForwardVersionAndEvidence(
      String role, String action) {
    authenticate(role);
    decide(action);
    switch (action) {
      case "submit" ->
          verify(service)
              .complete(registrationId, 7, "Automatic: Student registration completed.", localUser);
      case "reject" -> verify(service).reject(registrationId, 7, "Authority checked", localUser);
      default -> throw new AssertionError(action);
    }
    verifyNoInteractions(identity);
  }

  @ParameterizedTest
  @CsvSource({"system-admin,approve", "academic-admin,approve", "registry-officer,confirm"})
  void retiredApprovalCommandsCannotBypassAutomaticCompletion(String role, String action) {
    authenticate(role);
    ResponseStatusException exception =
        assertThrows(ResponseStatusException.class, () -> decide(action));
    assertEquals(410, exception.getStatusCode().value());
    verifyNoInteractions(service, identity);
  }

  @ParameterizedTest
  @CsvSource({
    "academic-admin,submit",
    "registry-officer,approve",
    "academic-admin,confirm",
    "student,confirm",
    "student,reject",
    "finance-officer,reject"
  })
  void unauthorisedDecisionCannotReachTheService(String role, String action) {
    authenticate(role);
    assertThrows(AccessDeniedException.class, () -> decide(action));
    verifyNoInteractions(service, identity);
  }

  @ParameterizedTest
  @ValueSource(strings = {"system-admin", "registry-officer"})
  void staffCreationReturnsLocationAndForwardsGovernedRequest(String role) {
    authenticate(role);
    var request =
        new CreateRegistration(
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            1,
            RegistrationType.NORMAL,
            Set.of());
    var summary = mock(RegistrationSummary.class);
    when(summary.id()).thenReturn(registrationId);
    when(service.create(request, localUser)).thenReturn(summary);
    var response = controller.create(authentication, request);
    assertEquals(201, response.getStatusCode().value());
    assertEquals(
        "/api/student-records/registrations/" + registrationId,
        response.getHeaders().getLocation().toString());
    assertSame(summary, response.getBody());
  }

  @Test
  void finalStudentDeclarationMustBeAccepted() {
    try (var validatorFactory = Validation.buildDefaultValidatorFactory()) {
      var validator = validatorFactory.getValidator();
      assertTrue(validator.validate(new CompleteOwnRegistration(0, true)).isEmpty());
      assertEquals(
          "The registration declaration must be accepted.",
          validator.validate(new CompleteOwnRegistration(0, false)).iterator().next().getMessage());
    }
  }

  @Test
  void studentEndpointsUseSynchronizedLocalIdentityInsteadOfAcceptingAClientStudentId() {
    authenticate("student");
    UUID studentUser = UUID.randomUUID();
    when(identity.syncCurrentUserId(authentication)).thenReturn(studentUser);
    UUID studentId = UUID.randomUUID();
    when(service.studentIdForUser(studentUser)).thenReturn(studentId);
    var query = Map.of("studentId", UUID.randomUUID().toString(), "search", "2026");
    controller.listMine(authentication, 1, 10, query);
    verify(register).myRegistrations(studentId, 1, 10, query);
    var request = new CreateOwnRegistration(UUID.randomUUID(), UUID.randomUUID(), 1, Set.of());
    var summary = mock(RegistrationSummary.class);
    when(summary.id()).thenReturn(registrationId);
    when(service.createForUser(request, studentUser)).thenReturn(summary);
    assertEquals(201, controller.createMine(authentication, request).getStatusCode().value());
    controller.completeMine(authentication, registrationId, new CompleteOwnRegistration(8, true));
    verify(service).completeForUser(registrationId, 8, studentUser);
    verify(identity, times(3)).syncCurrentUserId(authentication);
  }

  @ParameterizedTest
  @ValueSource(strings = {"registry-officer", "academic-admin", "applicant", "system-admin"})
  void nonStudentsCannotUseSelfServiceOwnershipEndpoints(String role) {
    authenticate(role);
    assertThrows(
        AccessDeniedException.class, () -> controller.listMine(authentication, 0, 25, Map.of()));
    assertThrows(
        AccessDeniedException.class,
        () ->
            controller.createMine(
                authentication,
                new CreateOwnRegistration(UUID.randomUUID(), UUID.randomUUID(), 1, Set.of())));
    assertThrows(
        AccessDeniedException.class,
        () ->
            controller.completeMine(
                authentication, registrationId, new CompleteOwnRegistration(0, true)));
    verifyNoInteractions(service, identity);
  }

  private void decide(String action) {
    var request = new RegistrationDecision(7, "Authority checked");
    switch (action) {
      case "submit" ->
          controller.complete(authentication, registrationId, new CompleteRegistration(7, null));
      case "approve" -> controller.approveAcademically(authentication, registrationId, request);
      case "confirm" -> controller.confirm(authentication, registrationId, request);
      case "reject" -> controller.reject(authentication, registrationId, request);
      default -> throw new AssertionError(action);
    }
  }

  private void authenticate(String role) {
    Jwt jwt =
        Jwt.withTokenValue("test-token")
            .header("alg", "none")
            .subject(UUID.randomUUID().toString())
            .claim("emhare_user_id", localUser.toString())
            .build();
    boolean manages = role.equals("system-admin") || role.equals("registry-officer");
    boolean reviews = role.equals("system-admin") || role.equals("academic-admin");
    List<SimpleGrantedAuthority> authorities =
        new java.util.ArrayList<>(List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    if (manages) {
      authorities.add(new SimpleGrantedAuthority("PERM_STUDENT_RECORDS_REGISTRATION_MANAGE"));
    }
    if (reviews) {
      authorities.add(
          new SimpleGrantedAuthority("PERM_STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW"));
    }
    authentication = new JwtAuthenticationToken(jwt, authorities);
    org.mockito.Mockito.doReturn(
            role.equals("student") ? "STUDENT" : role.equals("applicant") ? "APPLICANT" : "ADMIN")
        .when(portal)
        .portal(authentication);
    when(rbac.has(any(), eq("STUDENT_RECORDS_REGISTRATION_MANAGE"))).thenReturn(manages);
    when(rbac.has(any(), eq("STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW"))).thenReturn(reviews);
    SecurityContextHolder.getContext().setAuthentication(authentication);
  }
}
