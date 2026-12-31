package zw.ac.uz.emhare.coreidentity.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.coreidentity.api.model.*;
import zw.ac.uz.emhare.coreidentity.audit.CoreAuditService;
import zw.ac.uz.emhare.coreidentity.audit.CoreOperationalReport;
import zw.ac.uz.emhare.coreidentity.authorization.AuthorizationCurrentUserProfileService;
import zw.ac.uz.emhare.coreidentity.rbac.*;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.Country;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PermissionCategory;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.RoleScope;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.UserStatus;

/** Release 1 controller audit-boundary regressions. @author Tinashe K */
@ExtendWith(MockitoExtension.class)
class CoreIdentityControllerTest {

  @Mock private CoreIdentityService coreIdentityService;
  @Mock private UserAccessProvisioningService provisioningService;
  @Mock private EmhareCurrentUserResolver currentUserResolver;
  @Mock private CoreAuditService auditService;
  @Mock private AuthorizationCurrentUserProfileService authorizationCurrentUserProfileService;
  @Mock private Authentication authentication;

  private CoreIdentityController controller;
  private UUID actorId;

  @BeforeEach
  void setUp() {
    actorId = UUID.randomUUID();
    org.mockito.Mockito.lenient()
        .when(currentUserResolver.fromAuthentication(authentication))
        .thenReturn(
            Optional.of(
                new EmhareCurrentUser(
                    UUID.randomUUID(), actorId, "admin@uz.ac.zw", "admin", "Admin", Set.of())));
    controller =
        new CoreIdentityController(
            coreIdentityService,
            provisioningService,
            currentUserResolver,
            auditService,
            authorizationCurrentUserProfileService);
    org.mockito.Mockito.lenient()
        .when(authorizationCurrentUserProfileService.enrich(any(), any()))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void combinedSaveRequiresBothGrantsAndAcceptsRoleOnlyChanges() throws Exception {
    var method =
        CoreIdentityController.class.getMethod(
            "updateUserAccess", Authentication.class, UUID.class, UpdateUserAccessRequest.class);
    assertThat(
            method
                .getAnnotation(org.springframework.security.access.prepost.PreAuthorize.class)
                .value())
        .isEqualTo(
            "hasAuthority('PERM_CORE_USER_MANAGE') and hasAuthority('PERM_CORE_AUTHORIZATION_ASSIGN')");
    var userId = UUID.randomUUID();
    var user =
        new CoreUserSummary(
            userId, UUID.randomUUID(), "staff", "staff@test.org", null, "Staff", "ACTIVE", null);
    var changes =
        new zw.ac.uz.emhare.coreidentity.authorization.application.command.UserAssignmentChanges(
            List.of(), List.of(UUID.randomUUID()));
    when(coreIdentityService.userSummary(userId)).thenReturn(user);
    when(coreIdentityService.updateUserAccess(
            org.mockito.ArgumentMatchers.eq(userId),
            org.mockito.ArgumentMatchers.nullable(
                zw.ac.uz.emhare.coreidentity.rbac.application.command.UpdateUserCommand.class),
            org.mockito.ArgumentMatchers.eq(changes),
            org.mockito.ArgumentMatchers.eq(actorId)))
        .thenReturn(user);
    assertThat(
            controller.updateUserAccess(
                authentication, userId, new UpdateUserAccessRequest(null, changes)))
        .isSameAs(user);
    assertThat(
            controller.updateUserAccess(
                authentication,
                userId,
                new UpdateUserAccessRequest(
                    new UpdateUserRequest("Staff", null, UserStatus.ACTIVE), changes)))
        .isSameAs(user);
  }

  @Test
  void institutionProfile_readersMayReadButOnlyManagersMayChangeIt() throws Exception {
    String read =
        java.util.Arrays.stream(CoreIdentityController.class.getMethods())
            .filter(method -> method.getName().equals("institutionProfile"))
            .findFirst()
            .orElseThrow()
            .getAnnotation(org.springframework.security.access.prepost.PreAuthorize.class)
            .value();
    String change =
        java.util.Arrays.stream(CoreIdentityController.class.getMethods())
            .filter(method -> method.getName().equals("upsertInstitutionProfile"))
            .findFirst()
            .orElseThrow()
            .getAnnotation(zw.ac.uz.emhare.common.security.permission.RequiresPermission.class)
            .value();
    assertThat(read)
        .contains("PERM_CORE_INSTITUTION_READ")
        .contains("PERM_CORE_INSTITUTION_MANAGE");
    assertThat(change).isEqualTo("CORE_INSTITUTION_MANAGE");
  }

  @Test
  void auditActorLookupUsesExistingAuditPermissionAndReturnsNamesOnly() throws Exception {
    var method = CoreIdentityController.class.getMethod("auditActors", List.class);
    assertThat(
            method
                .getAnnotation(zw.ac.uz.emhare.common.security.permission.RequiresPermission.class)
                .value())
        .isEqualTo("CORE_AUDIT_READ");
    when(coreIdentityService.auditActorNames(List.of(actorId)))
        .thenReturn(Map.of(actorId, "Test Operator"));
    assertThat(controller.auditActors(List.of(actorId)))
        .containsExactlyEntriesOf(Map.of(actorId, "Test Operator"));
  }

  @Test
  void readsCountryRegisterDetailsWithExplicitVisibility() {
    EntityManager manager = mock(EntityManager.class);
    UUID countryId = UUID.randomUUID();
    Country record = new Country("ZW", "ZWE", "Zimbabwe", "Zimbabwean");
    when(manager.find(Country.class, countryId)).thenReturn(record);
    var result =
        new CompactRegisterController(manager).readLookupSets("countries", countryId, false, false);
    assertThat(result.details().title()).isEqualTo("Zimbabwe");
  }

  @Test
  void auditReadsAndSessionSync_shouldDelegateToReleaseOneServices() {
    when(coreIdentityService.coreStatistics()).thenReturn(Map.of("userCount", 3L));
    CoreOperationalReport report =
        new CoreOperationalReport(Instant.now(), Map.of("userCount", 3L), 2, 4);
    when(auditService.operationalReport(any())).thenReturn(report);
    when(auditService.recentEvents()).thenReturn(List.of());

    assertThat(controller.auditEvents()).isEmpty();
    assertThat(controller.operationalReport()).isSameAs(report);
    controller.me(authentication, new MockHttpServletRequest());

    verify(coreIdentityService).syncAuthenticatedUser(any(), any(), any(), any());
  }

  @Test
  void capturesBoundedBrowserAndEdgeAddressForNewLoginSessions() throws Exception {
    var token = jwtAuthentication(Map.of("sid", "session-metadata"));
    var user =
        new EmhareCurrentUser(
            UUID.randomUUID(), actorId, "admin@uz.ac.zw", "admin", "Admin", Set.of());
    when(currentUserResolver.fromAuthentication(token)).thenReturn(Optional.of(user));
    var mvc = MockMvcBuilders.standaloneSetup(controller).build();
    String browser = "Mozilla/5.0 Firefox/122 " + "a".repeat(500);
    mvc.perform(
            get("/api/core/me")
                .principal(token)
                .header("X-Forwarded-For", "192.0.2.12, 10.1.1.1")
                .header("X-Emhare-Client-IP", "2001:db8::10")
                .header("User-Agent", browser))
        .andExpect(status().isOk());
    verify(coreIdentityService)
        .syncAuthenticatedUser(user, "2001:db8::10", browser.substring(0, 500), "session-metadata");
  }

  @Test
  void me_shouldUseSidAndFallBackToJtiForIdentitySessionTracking() {
    JwtAuthenticationToken sessionAuthentication =
        jwtAuthentication(Map.of("sid", "session-1", "jti", "token-1"));
    JwtAuthenticationToken tokenAuthentication = jwtAuthentication(Map.of("jti", "token-2"));
    JwtAuthenticationToken blankSessionAuthentication =
        jwtAuthentication(Map.of("sid", " ", "jti", "token-3"));
    EmhareCurrentUser currentUser =
        new EmhareCurrentUser(
            UUID.randomUUID(), actorId, "admin@uz.ac.zw", "admin", "Admin", Set.of());
    when(currentUserResolver.fromAuthentication(sessionAuthentication))
        .thenReturn(Optional.of(currentUser));
    when(currentUserResolver.fromAuthentication(tokenAuthentication))
        .thenReturn(Optional.of(currentUser));
    when(currentUserResolver.fromAuthentication(blankSessionAuthentication))
        .thenReturn(Optional.of(currentUser));

    controller.me(sessionAuthentication, new MockHttpServletRequest());
    controller.me(tokenAuthentication, new MockHttpServletRequest());
    controller.me(blankSessionAuthentication, new MockHttpServletRequest());

    verify(coreIdentityService).syncAuthenticatedUser(currentUser, null, null, "session-1");
    verify(coreIdentityService).syncAuthenticatedUser(currentUser, null, null, "token-2");
    verify(coreIdentityService).syncAuthenticatedUser(currentUser, null, null, "token-3");
  }

  @Test
  void governedMutations_shouldRecordReadableAuditEvidence() {
    UUID recordId = UUID.randomUUID();
    CoreUserSummary user =
        new CoreUserSummary(
            recordId, UUID.randomUUID(), "staff", "staff@uz.ac.zw", null, "Staff", "ACTIVE", null);
    RoleSummary role = new RoleSummary(recordId, "REGISTRY", "Registry", RoleScope.SYSTEM, false);
    PermissionSummary permission =
        new PermissionSummary(recordId, "CORE_READ", "Read", PermissionCategory.CORE, "Read Core");
    RolePermissionSummary grant =
        new RolePermissionSummary(
            recordId, recordId, recordId, "CORE_READ", "Read", PermissionCategory.CORE);
    UserRoleAssignmentSummary assignment =
        new UserRoleAssignmentSummary(
            recordId, recordId, "REGISTRY", "Registry", null, Instant.now(), null);
    CountrySummary country = new CountrySummary(recordId, "ZW", "ZWE", "Zimbabwe", "Zimbabwean");
    LookupSetSummary lookupSet = new LookupSetSummary(recordId, "GENDER", "Gender", "Values");
    LookupValueSummary lookupValue =
        new LookupValueSummary(recordId, recordId, "GENDER", "F", "Female", 1, true);
    InstitutionProfileSummary profile =
        new InstitutionProfileSummary(
            recordId,
            "UZ",
            "University of Zimbabwe",
            "University of Zimbabwe",
            "Dr Jane Dube",
            "USD",
            "ZW",
            "Africa/Harare",
            "{}",
            "{}",
            "{\"bankName\":\"CBZ BANK\"}",
            "UZ");

    when(coreIdentityService.institutionProfile()).thenReturn(profile);
    when(coreIdentityService.upsertInstitutionProfile(any())).thenReturn(profile);
    when(coreIdentityService.registerUser(any())).thenReturn(user);
    when(coreIdentityService.userSummary(recordId)).thenReturn(user);
    when(coreIdentityService.updateUser(any(), any())).thenReturn(user);
    when(coreIdentityService.createRole(any())).thenReturn(role);
    when(coreIdentityService.roleSummary(recordId)).thenReturn(role);
    when(coreIdentityService.updateRole(any(), any())).thenReturn(role);
    when(coreIdentityService.createPermission(any())).thenReturn(permission);
    when(coreIdentityService.permissionSummary(recordId)).thenReturn(permission);
    when(coreIdentityService.updatePermission(any(), any())).thenReturn(permission);
    when(coreIdentityService.grantPermissionToRole(any(), any())).thenReturn(grant);
    when(coreIdentityService.assignRole(any())).thenReturn(assignment);
    when(coreIdentityService.updateRoleAssignmentAcademicUnit(any(), any(), any()))
        .thenReturn(assignment);
    when(coreIdentityService.upsertCountry(any())).thenReturn(country);
    when(coreIdentityService.upsertLookupSet(any())).thenReturn(lookupSet);
    when(coreIdentityService.upsertLookupValue(any(), any())).thenReturn(lookupValue);
    when(provisioningService.provisionUserAccess(any()))
        .thenReturn(
            new ProvisionedUserAccessSummary(user, List.of(), true, "secret-never-audited"));

    controller.upsertInstitutionProfile(
        authentication,
        new UpsertInstitutionProfileRequest(
            "UZ",
            "University of Zimbabwe",
            "University of Zimbabwe",
            "Dr Jane Dube",
            "USD",
            "ZW",
            "Africa/Harare",
            "{}",
            "{}",
            "{\"bankName\":\"CBZ BANK\"}",
            "UZ"));
    controller.registerUser(
        authentication, new RegisterUserRequest(null, "staff", "staff@uz.ac.zw", "Staff"));
    controller.provisionUserAccess(
        authentication,
        new ProvisionUserAccessRequest(
            null,
            "staff",
            "staff@uz.ac.zw",
            "Staff",
            null,
            List.of(new ProvisionedRoleAssignmentRequest(recordId, null, Instant.now(), null))));
    controller.updateUser(
        authentication, recordId, new UpdateUserRequest("Staff", null, UserStatus.ACTIVE));
    controller.deleteUser(authentication, recordId);
    controller.createRole(
        authentication, new CreateRoleRequest("REGISTRY", "Registry", RoleScope.SYSTEM, false));
    controller.updateRole(
        authentication, recordId, new UpdateRoleRequest("Registry", RoleScope.SYSTEM, false));
    controller.deleteRole(authentication, recordId);
    controller.createPermission(
        authentication,
        new CreatePermissionRequest("CORE_READ", "Read", PermissionCategory.CORE, "Read Core"));
    controller.updatePermission(
        authentication,
        recordId,
        new UpdatePermissionRequest("Read", PermissionCategory.CORE, "Read Core"));
    controller.deletePermission(authentication, recordId);
    controller.grantPermission(authentication, recordId, new GrantPermissionRequest(recordId));
    controller.revokePermission(authentication, recordId, recordId);
    controller.assignRole(
        authentication, recordId, new AssignRoleRequest(recordId, null, Instant.now()));
    controller.updateRoleAssignmentAcademicUnit(
        authentication, recordId, recordId, new UpdateRoleAssignmentAcademicUnitRequest(recordId));
    controller.expireRoleAssignment(authentication, recordId, recordId);
    controller.upsertCountry(
        authentication, new UpsertCountryRequest("ZW", "ZWE", "Zimbabwe", "Zimbabwean"));
    controller.deleteCountry(authentication, recordId);
    controller.upsertLookupSet(
        authentication, new UpsertLookupSetRequest("GENDER", "Gender", "Values"));
    controller.deleteLookupSet(authentication, recordId);
    controller.upsertLookupValue(
        authentication, recordId, new UpsertLookupValueRequest("F", "Female", 1, true));
    controller.deleteLookupValue(authentication, recordId);

    verify(auditService, org.mockito.Mockito.times(22))
        .record(any(), anyString(), anyString(), any(), anyString(), any(), any());
  }

  private JwtAuthenticationToken jwtAuthentication(Map<String, Object> claims) {
    Jwt.Builder builder =
        Jwt.withTokenValue(UUID.randomUUID().toString())
            .header("alg", "none")
            .subject(UUID.randomUUID().toString());
    claims.forEach(builder::claim);
    return new JwtAuthenticationToken(builder.build());
  }
}
