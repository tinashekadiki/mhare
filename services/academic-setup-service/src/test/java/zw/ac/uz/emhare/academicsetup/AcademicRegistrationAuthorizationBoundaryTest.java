package zw.ac.uz.emhare.academicsetup;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClientResponseException;
import zw.ac.uz.emhare.academicsetup.api.controller.AcademicRegistrationRuleController;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.CreateModuleOfferingPolicy;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.CreateModuleRequirement;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.ModuleOfferingPolicySummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.ModuleRequirementSummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.VersionedApproval;
import zw.ac.uz.emhare.academicsetup.application.AcademicRegistrationRuleAdministrationService;
import zw.ac.uz.emhare.academicsetup.domain.model.CurriculumModuleRequirement;
import zw.ac.uz.emhare.academicsetup.integration.CoreIdentityClient;
import zw.ac.uz.emhare.academicsetup.integration.CoreIdentityClient.AuthorizationAccessSummary;
import zw.ac.uz.emhare.academicsetup.integration.CoreIdentityClient.AuthorizationGrantSummary;
import zw.ac.uz.emhare.academicsetup.integration.CoreIdentityClient.CoreCurrentUserProfile;
import zw.ac.uz.emhare.academicsetup.integration.CoreIdentityClient.CoreUserSummary;
import zw.ac.uz.emhare.academicsetup.integration.http.CoreIdentityHttpService;
import zw.ac.uz.emhare.academicsetup.security.AcademicSetupRbacGuard;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;

/**
 * @author Tinashe K
 */
class AcademicRegistrationAuthorizationBoundaryTest {

  @Test
  void delegatesRegistrationRuleAdministrationAndResolvesTheAuditActor() {
    AcademicRegistrationRuleAdministrationService service =
        mock(AcademicRegistrationRuleAdministrationService.class);
    EmhareCurrentUserResolver users = mock(EmhareCurrentUserResolver.class);
    Authentication authentication = mock(Authentication.class);
    UUID actorId = UUID.randomUUID();
    when(users.fromAuthentication(authentication))
        .thenReturn(
            Optional.of(
                new EmhareCurrentUser(
                    UUID.randomUUID(), actorId, "dean@uz.ac.zw", "dean", "Dean", Set.of())));
    AcademicRegistrationRuleController controller =
        new AcademicRegistrationRuleController(service, users);
    UUID programmeVersionId = UUID.randomUUID();
    UUID periodId = UUID.randomUUID();
    UUID requirementId = UUID.randomUUID();
    UUID offeringId = UUID.randomUUID();
    CreateModuleRequirement requirementCommand =
        new CreateModuleRequirement(
            UUID.randomUUID(),
            UUID.randomUUID(),
            CurriculumModuleRequirement.Type.PREREQUISITE,
            BigDecimal.valueOf(50),
            "Curriculum approved");
    CreateModuleOfferingPolicy offeringCommand =
        new CreateModuleOfferingPolicy(
            periodId, UUID.randomUUID(), 40, List.of(), "Timetable approved");
    ModuleRequirementSummary requirement = mock(ModuleRequirementSummary.class);
    ModuleOfferingPolicySummary offering = mock(ModuleOfferingPolicySummary.class);
    when(service.requirements(programmeVersionId)).thenReturn(List.of(requirement));
    when(service.createRequirement(requirementCommand)).thenReturn(requirement);
    when(service.activateRequirement(requirementId, 2, actorId)).thenReturn(requirement);
    when(service.offerings(periodId, programmeVersionId)).thenReturn(List.of(offering));
    when(service.createOffering(offeringCommand)).thenReturn(offering);
    when(service.activateOffering(offeringId, 3, actorId)).thenReturn(offering);

    assertSame(requirement, controller.requirements(programmeVersionId).getFirst());
    assertSame(requirement, controller.createRequirement(requirementCommand));
    assertSame(
        requirement,
        controller.activateRequirement(requirementId, new VersionedApproval(2), authentication));
    assertSame(offering, controller.offerings(periodId, programmeVersionId).getFirst());
    assertSame(offering, controller.createOffering(offeringCommand));
    assertSame(
        offering,
        controller.activateOffering(offeringId, new VersionedApproval(3), authentication));
  }

  @Test
  void controllerFailsClosedWithoutAnAuthenticatedOperatorIdentity() {
    EmhareCurrentUserResolver users = mock(EmhareCurrentUserResolver.class);
    when(users.fromAuthentication(any())).thenReturn(Optional.empty());
    AcademicRegistrationRuleController controller =
        new AcademicRegistrationRuleController(
            mock(AcademicRegistrationRuleAdministrationService.class), users);

    assertThrows(
        IllegalStateException.class,
        () ->
            controller.activateRequirement(
                UUID.randomUUID(), new VersionedApproval(0), mock(Authentication.class)));
  }

  @Test
  void coreIdentityClientUsesTheBearerTokenAndSupportsBothCapabilitySources() {
    CoreIdentityHttpService http = mock(CoreIdentityHttpService.class);
    CoreIdentityClient client = new CoreIdentityClient(http);
    Jwt jwt =
        Jwt.withTokenValue("academic-token")
            .header("alg", "none")
            .subject(UUID.randomUUID().toString())
            .issuedAt(Instant.parse("2026-08-30T10:00:00Z"))
            .expiresAt(Instant.parse("2026-08-30T11:00:00Z"))
            .build();
    JwtAuthenticationToken authentication = new JwtAuthenticationToken(jwt);
    AuthorizationGrantSummary grant =
        new AuthorizationGrantSummary(
            UUID.randomUUID(),
            "DYNAMIC_REVIEWER",
            "ACADEMIC_REGISTRATION_RULE_APPROVE",
            "INSTITUTION",
            null);
    CoreCurrentUserProfile profile =
        new CoreCurrentUserProfile(
            new CoreUserSummary(UUID.randomUUID()),
            List.of(),
            List.of(),
            List.of("ACADEMIC_REGISTRATION_RULE_READ"),
            true,
            new AuthorizationAccessSummary(UUID.randomUUID(), List.of(grant), List.of(), 4));
    when(http.syncCurrentUser("Bearer academic-token")).thenReturn(profile);

    assertSame(profile, client.syncCurrentUser(authentication));
    assertTrue(profile.hasCapability("ACADEMIC_REGISTRATION_RULE_READ"));
    assertTrue(profile.hasCapability("ACADEMIC_REGISTRATION_RULE_APPROVE"));
    assertFalse(profile.hasCapability("ACADEMIC_REGISTRATION_RULE_MANAGE"));
    assertFalse(
        new CoreCurrentUserProfile(null, null, null, null, false, null)
            .hasCapability("ACADEMIC_REGISTRATION_RULE_READ"));
    verify(http).syncCurrentUser("Bearer academic-token");
  }

  @Test
  void coreIdentityClientClassifiesRejectedUnavailableAndInvalidAuthentication() {
    CoreIdentityHttpService http = mock(CoreIdentityHttpService.class);
    CoreIdentityClient client = new CoreIdentityClient(http);
    JwtAuthenticationToken authentication = token();
    doReturn(null).when(http).syncCurrentUser(any());
    assertThrows(
        ServiceDependencyUnavailableException.class, () -> client.syncCurrentUser(authentication));

    RestClientResponseException rejected = new HttpClientErrorException(HttpStatus.FORBIDDEN);
    doThrow(rejected).when(http).syncCurrentUser(any());
    assertThrows(AccessDeniedException.class, () -> client.syncCurrentUser(authentication));

    RestClientResponseException failed = new HttpServerErrorException(HttpStatus.BAD_GATEWAY);
    doThrow(failed).when(http).syncCurrentUser(any());
    assertThrows(
        ServiceDependencyUnavailableException.class, () -> client.syncCurrentUser(authentication));

    ServiceDependencyUnavailableException unavailable =
        new ServiceDependencyUnavailableException("offline", null);
    doThrow(unavailable).when(http).syncCurrentUser(any());
    assertSame(
        unavailable,
        assertThrows(
            ServiceDependencyUnavailableException.class,
            () -> client.syncCurrentUser(authentication)));

    doThrow(new IllegalArgumentException("transport")).when(http).syncCurrentUser(any());
    assertThrows(
        ServiceDependencyUnavailableException.class, () -> client.syncCurrentUser(authentication));
    assertThrows(
        ServiceDependencyUnavailableException.class,
        () -> client.syncCurrentUser(new TestingAuthenticationToken("user", "token")));
  }

  @Test
  void rbacSupportsDynamicCapabilitiesAdminRecoveryAndAnonymousDenial() {
    EmhareCurrentUserResolver users = mock(EmhareCurrentUserResolver.class);
    CoreIdentityClient identity = mock(CoreIdentityClient.class);
    Authentication authentication = mock(Authentication.class);
    AcademicSetupRbacGuard guard = new AcademicSetupRbacGuard(users, identity);

    when(users.fromAuthentication(authentication)).thenReturn(Optional.empty());
    assertFalse(guard.has(authentication, "ACADEMIC_REGISTRATION_RULE_READ"));

    when(users.fromAuthentication(authentication))
        .thenReturn(
            Optional.of(
                new EmhareCurrentUser(
                    UUID.randomUUID(),
                    null,
                    "admin@uz.ac.zw",
                    "admin",
                    "Admin",
                    Set.of("system-admin"))));
    assertTrue(guard.has(authentication, "ACADEMIC_REGISTRATION_RULE_APPROVE"));

    when(users.fromAuthentication(authentication))
        .thenReturn(
            Optional.of(
                new EmhareCurrentUser(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    "mixed@uz.ac.zw",
                    "mixed",
                    "Mixed",
                    Set.of())));
    CoreCurrentUserProfile profile = mock(CoreCurrentUserProfile.class);
    when(identity.syncCurrentUser(authentication)).thenReturn(profile);
    when(profile.hasCapability("ACADEMIC_REGISTRATION_RULE_READ")).thenReturn(true);
    assertTrue(guard.has(authentication, "ACADEMIC_REGISTRATION_RULE_READ"));
    assertFalse(guard.has(authentication, "ACADEMIC_REGISTRATION_RULE_MANAGE"));
  }

  private JwtAuthenticationToken token() {
    Jwt jwt =
        Jwt.withTokenValue("token")
            .header("alg", "none")
            .subject(UUID.randomUUID().toString())
            .issuedAt(Instant.parse("2026-08-30T10:00:00Z"))
            .expiresAt(Instant.parse("2026-08-30T11:00:00Z"))
            .build();
    return new JwtAuthenticationToken(jwt);
  }
}
