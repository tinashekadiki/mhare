package zw.ac.uz.emhare.coreidentity.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static zw.ac.uz.emhare.testsupport.security.WorkflowTestAuthentication.asRealmUser;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CapabilityDefinition;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CapabilityGrantCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CapabilityManifestCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CreateAssignmentCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CreateRoleBundleCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.CreateRoleVersionCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.AuthorizationGovernanceCommands.ScopeSlotCommand;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.UserAssignmentChanges;
import zw.ac.uz.emhare.coreidentity.authorization.application.command.UserAssignmentChanges.Selection;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPermissionGroup;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRiskLevel;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationVersionPolicy;

/** PostgreSQL lifecycle and effective user/group capability query. @author Tinashe K */
@Testcontainers
@Transactional
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(
    properties = {
      "eureka.client.enabled=false",
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "spring.task.scheduling.enabled=false",
      "emhare.messaging.integration-enabled=false",
      "emhare.identity-provisioning.keycloak.client-secret=isolated-test-secret",
      // These scenarios prove strict maker-checker; self-approval is covered separately.
      "emhare.authorization.allow-self-approval=false"
    })
class AuthorizationEffectiveAccessPostgresqlTest {

  @Container
  static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))
          .withDatabaseName("emhare_core_identity")
          .withUsername("emhare_service")
          .withPassword("emhare_test_password");

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    Flyway.configure()
        .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @Autowired EntityManager entities;
  @Autowired AuthorizationRegister register;
  @Autowired zw.ac.uz.emhare.coreidentity.rbac.CoreIdentityService identities;

  @Autowired
  zw.ac.uz.emhare.coreidentity.provisioning.StudentPortalAccessProvisioningService
      portalProvisioning;

  @Autowired AuthorizationCurrentUserProfileService profiles;

  @Test
  void academicUnitApprovalOpensOnlyStaffPortalWithoutChangingTheSessionOrAddingLegacyRoles() {
    var principal =
        new zw.ac.uz.emhare.common.security.EmhareCurrentUser(
            UUID.randomUUID(),
            null,
            "reviewer@example.test",
            "reviewer",
            "Reviewer",
            Set.of("applicant"));
    var account = identities.syncAuthenticatedUser(principal).user();
    var faculty = UUID.randomUUID();
    var role =
        register.roles(Map.of("search", "ACADEMIC_UNIT_STAFF", "summary", "true")).items().stream()
            .filter(item -> item.code().equals("ACADEMIC_UNIT_STAFF"))
            .findFirst()
            .orElseThrow();
    var maker = UUID.randomUUID();
    var assignment =
        governanceService.assignDuringProvisioning(
            account.id(), role.id(), faculty, null, Instant.now(), maker);
    entities.flush();
    var applicant = profiles.enrich(identities.syncAuthenticatedUser(principal), null);
    assertThat(applicant.portalAccess()).isEqualTo("APPLICANT");
    var original = applicant.roleAssignments().getFirst();
    governanceService.requestUserChanges(
        account.id(),
        new UserAssignmentChanges(List.of(), List.of(), List.of(original.id())),
        maker);
    var removal =
        governanceService.listPendingApprovals().stream()
            .filter(request -> request.targetId().equals(original.id()))
            .findFirst()
            .orElseThrow();
    governanceService.decideApproval(removal.id(), UUID.randomUUID(), true, "End applicant access");
    entities.flush();
    var pending = profiles.enrich(identities.syncAuthenticatedUser(principal), null);
    assertThat(pending.portalAccess()).isEqualTo("NONE");
    assertThat(pending.operationalAccess()).isFalse();
    var mapper = new tools.jackson.databind.ObjectMapper();
    assertThat(mapper.valueToTree(pending).path("portalApprovalPending").asBoolean(false)).isTrue();
    approveAssignment(assignment.id(), UUID.randomUUID());
    entities.flush();
    var approved = profiles.enrich(identities.syncAuthenticatedUser(principal), null);
    assertThat(approved.portalAccess()).isEqualTo("ADMIN");
    assertThat(mapper.valueToTree(approved).path("portalApprovalPending").asBoolean(true))
        .isFalse();
    assertThat(approved.roleAssignments()).isEmpty();
    assertThat(approved.authorizationAccess().grants())
        .isNotEmpty()
        .allMatch(grant -> faculty.equals(grant.scopeId()));
  }

  @Test
  void preparedAccessIsInactiveUntilCompletionAndStaleApplicantClaimCannotRestoreIt() {
    var principal =
        new zw.ac.uz.emhare.common.security.EmhareCurrentUser(
            java.util.UUID.randomUUID(),
            null,
            "returning@example.test",
            "returning",
            "Returning Learner",
            java.util.Set.of("applicant"));
    var profile = identities.syncAuthenticatedUser(principal, null, null);
    assertThat(profile.portalAccess()).isEqualTo("APPLICANT");
    var request =
        new zw.ac.uz.emhare.common.messaging.StudentPortalAccessProvisioningRequestedEvent(
            java.util.UUID.randomUUID(),
            1,
            java.time.Instant.now(),
            java.util.UUID.randomUUID(),
            java.util.UUID.randomUUID(),
            "R270123A",
            profile.user().id());
    portalProvisioning.ensureAccess(request);
    entities.flush();
    entities.clear();
    assertThat(identities.syncAuthenticatedUser(principal, null, null).portalAccess())
        .isEqualTo("APPLICANT");
    var completed =
        new zw.ac.uz.emhare.common.messaging.StudentConversionCompletedEvent(
            java.util.UUID.randomUUID(),
            1,
            java.time.Instant.now(),
            request.conversionRequestId(),
            request.studentId(),
            request.studentNumber(),
            request.userId(),
            java.util.UUID.randomUUID(),
            java.util.UUID.randomUUID(),
            java.util.UUID.randomUUID());
    portalProvisioning.activate(completed);
    entities.flush();
    entities.clear();
    portalProvisioning.activate(completed);
    var current = identities.syncAuthenticatedUser(principal, null, null);
    assertThat(current.portalAccess()).isEqualTo("STUDENT");
    assertThat(current.roleAssignments())
        .extracting(row -> row.roleCode())
        .containsExactly("STUDENT");
    assertThat(
            new tools.jackson.databind.ObjectMapper()
                .valueToTree(current)
                .path("portalAccess")
                .asString())
        .isEqualTo("STUDENT");
  }

  @Test
  void queriesMatchedAuthorizationPagesAndHydratesOnlyRequestedOptions() {
    var roles =
        register.roles(
            Map.of("size", "1", "search", "APPLICANT", "sort", "name", "summary", "true"));
    assertThat(roles.items()).hasSize(1);
    assertThat(roles.items().getFirst().versions()).isEmpty();
    var options = register.roleOptions(Map.of("ids", roles.items().getFirst().id().toString()));
    var versionController =
        new zw.ac.uz.emhare.coreidentity.api.controller.AuthorizationRegisterController(
            register, directAssignments);
    var bundleId = roles.items().getFirst().id();
    var published =
        versionController.versionOptions(bundleId, Map.of("search", "Version ", "size", "1"));
    assertThat(published.items()).hasSize(1);
    var selection = Map.of("ids", published.items().getFirst().id());
    assertThat(versionController.versionOptions(bundleId, selection).items())
        .isEqualTo(published.items());
    assertThat(versionController.versionOptions(java.util.UUID.randomUUID(), selection).items())
        .isEmpty();
    assertThat(options.items()).hasSize(1);
    assertThat(register.approvals(Map.of("search", "missing")).items()).isEmpty();
    assertThat(register.sync(Map.of("search", "missing")).items()).isEmpty();
    assertThat(
            register
                .assignments(
                    AuthorizationPrincipalType.USER, "missing", Map.of("search", "missing"))
                .items())
        .isEmpty();
    var capabilities = register.capabilities(Map.of("size", "1", "search", "ADMISSIONS"));
    assertThat(capabilities.items()).hasSize(1);
    var code = capabilities.items().getFirst().code();
    assertThat(register.capabilityOptions(Map.of("ids", code)).items()).hasSize(1);
    assertThat(register.groupOptions(Map.of("size", "1"), false).items()).hasSize(1);
    assertThat(
            register
                .groupOptions(Map.of("serviceCode", "ADMISSIONS", "search", "absent"), true)
                .items())
        .isEmpty();
    assertThat(
            register
                .capabilities(
                    Map.of(
                        "serviceCode", "ADMISSIONS", "groupCode", "absent", "assignable", "true"))
                .items())
        .isEmpty();
    assertThatThrownBy(() -> register.assignments(AuthorizationPrincipalType.USER, "  ", Map.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> register.roleOptions(Map.of("ids", "id,".repeat(101))))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> register.groupOptions(Map.of("size", "101"), false))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Autowired AuthorizationGovernanceService governanceService;
  @Autowired AuthorizationPolicyService policyService;
  @Autowired zw.ac.uz.emhare.coreidentity.rbac.CoreIdentityService identity;

  @Test
  void selfServiceRolesResolveTheirOwnScopeAndRetiredRolesCannotBeAssigned() {
    var applicant =
        register.roles(Map.of("search", "APPLICANT", "summary", "true")).items().stream()
            .filter(item -> item.code().equals("APPLICANT"))
            .findFirst()
            .orElseThrow();
    var user = UUID.randomUUID();
    var maker = UUID.randomUUID();
    var requested =
        governanceService.assignDuringProvisioning(
            user, applicant.id(), null, null, Instant.now(), maker);
    assertThat(requested.scopeBindings()).containsValue("SELF");
    var other = createMixedRole("RETIRED_FACULTY_ROLE");
    publishRole(other, maker, UUID.randomUUID());
    entities
        .find(
            zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleBundle.class,
            other.id())
        .retire();
    assertThat(register.roleOptions(Map.of("ids", other.id().toString())).items()).isEmpty();
    assertThatThrownBy(
            () ->
                governanceService.assignDuringProvisioning(
                    user, other.id(), UUID.randomUUID(), null, Instant.now(), maker))
        .hasMessageContaining("Retired roles");
  }

  @Test
  void provisioningRejectsOutdatedScopesAndAllowsSeparateFacultyAssignments() {
    var role = createMixedRole("FACULTY_OPERATIONS");
    var user = UUID.randomUUID();
    var maker = UUID.randomUUID();
    var faculty = UUID.randomUUID();
    assertThatThrownBy(
            () ->
                governanceService.assignDuringProvisioning(
                    user, role.id(), faculty, null, Instant.now(), maker))
        .hasMessageContaining("published role");
    publishRole(role, maker, UUID.randomUUID());
    assertThatThrownBy(
            () ->
                governanceService.assignDuringProvisioning(
                    user, role.id(), null, Map.of("oldSlot", "invalid"), Instant.now(), maker))
        .hasMessageContaining("scopes have changed");
    assertThatThrownBy(
            () ->
                governanceService.assignDuringProvisioning(
                    user, role.id(), null, null, Instant.now(), maker))
        .hasMessageContaining("faculty");
    var first =
        governanceService.assignDuringProvisioning(
            user, role.id(), faculty, null, Instant.now(), maker);
    var second =
        governanceService.assignDuringProvisioning(
            user, role.id(), UUID.randomUUID(), null, Instant.now(), maker);
    assertThat(second.id()).isNotEqualTo(first.id());
    assertThat(first.scopeBindings()).containsEntry("faculty", faculty.toString());
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void provisioningUsesThePublishedRoleWithoutGrantingClassicAccess(
      boolean realmDefaultsToApplicant) {
    var maker = UUID.randomUUID();
    var role = createMixedRole("DYNAMIC_ADMISSIONS_CLERK");
    publishRole(role, maker, UUID.randomUUID());
    var faculty = UUID.randomUUID();
    var command =
        new zw.ac.uz.emhare.coreidentity.rbac.application.command.ProvisionUserAccessCommand(
            maker,
            UUID.randomUUID(),
            "clerk",
            "clerk@example.test",
            "Admissions Clerk",
            null,
            List.of(
                new zw.ac.uz.emhare.coreidentity.rbac.application.command
                    .ProvisionedRoleAssignmentCommand(
                    role.id(),
                    null,
                    null,
                    Map.of("institution", "INSTITUTION", "faculty", faculty.toString()))));
    var result = identity.provisionUserAccess(command);
    assertThat(result.roleAssignments())
        .singleElement()
        .extracting(a -> a.roleCode())
        .isEqualTo(role.code());
    assertThat(policyService.effectiveAccess(result.user().id(), Set.of()).grants()).isEmpty();
    var signedIn =
        identity.syncAuthenticatedUser(
            new zw.ac.uz.emhare.common.security.EmhareCurrentUser(
                result.user().keycloakUserId(),
                result.user().id(),
                result.user().email(),
                result.user().username(),
                result.user().displayName(),
                realmDefaultsToApplicant ? Set.of("applicant") : Set.of()));
    assertThat(signedIn.roleAssignments()).isEmpty();
    var requested = result.roleAssignments().getFirst();
    assertThat(requested.status()).isEqualTo("PENDING_APPROVAL");
    assertThat(requested.scopeBindings()).containsEntry("faculty", faculty.toString());
    assertThat(identity.provisionUserAccess(command).roleAssignments()).containsExactly(requested);
    assertThat(governanceService.hasDirectAccess(result.user().id(), Instant.now())).isFalse();
    var approval =
        governanceService.listPendingApprovals().stream()
            .filter(item -> item.targetId().equals(requested.id()))
            .findFirst()
            .orElseThrow();
    governanceService.decideApproval(
        approval.id(), UUID.randomUUID(), true, "Approved by reviewer");
    entities.flush();
    assertThat(governanceService.hasDirectAccess(result.user().id(), Instant.now())).isTrue();
    assertThat(
            jdbcTemplate.queryForObject(
                "select count(*) from user_role_assignments where user_id=?",
                Integer.class,
                result.user().id()))
        .isZero();
  }

  @Autowired CorePermissionSource permissionSource;
  @Autowired JdbcTemplate jdbcTemplate;
  @Autowired org.springframework.web.context.WebApplicationContext webContext;

  private String admissionsStaff(UUID caller, String query, int expectedStatus) {
    var response = new java.util.concurrent.atomic.AtomicReference<String>();
    var mvc =
        org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(webContext)
            .build();
    asRealmUser(
        caller,
        "staff",
        () -> {
          try {
            response.set(
                mvc.perform(get("/api/core/admissions/action-staff?" + query))
                    .andExpect(status().is(expectedStatus))
                    .andReturn()
                    .getResponse()
                    .getContentAsString());
          } catch (Exception error) {
            throw new AssertionError(error);
          }
        });
    return response.get();
  }

  @Autowired DirectAssignments directAssignments;

  @Test
  void directRemovalRejectsAChangedGrantAndKeepsItsAccess() {
    var user = UUID.randomUUID();
    var id = activeOfficer(user);
    governanceService.requestUserChanges(
        user, new UserAssignmentChanges(List.of(), List.of(), List.of(id)), UUID.randomUUID());
    entities.flush();
    entities.clear();
    var pending = pendingApproval("REVOCATION", id);
    assertThat(pending.requestSnapshot()).doesNotContainKey("originalVersions");
    assertThatThrownBy(() -> directAssignments.requireOriginal(id, UUID.randomUUID()))
        .isInstanceOf(IllegalArgumentException.class);
    var versions = directAssignments.versions(user, id, true);
    jdbcTemplate.update("update user_role_assignments set version=version+1 where id=?", id);
    entities.clear();
    assertThatThrownBy(
            () -> governanceService.decideApproval(pending.id(), UUID.randomUUID(), true, "Remove"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("changed");
    assertThatThrownBy(
            () -> directAssignments.expire(user, versions, UUID.randomUUID(), Instant.now()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("changed");
    assertThat(directAssignments.page(user, Map.of()).items()).hasSize(1);
  }

  @Test
  void cancelScheduledDirectGrantWithoutChangingGroupAccess() {
    var user = UUID.randomUUID();
    var id = activeOfficer(user);
    var maker = UUID.randomUUID();
    jdbcTemplate.update(
        "update user_role_assignments set starts_at=now()+interval '1 day', ends_at=now()+interval"
            + " '3 days' where id=?",
        id);
    jdbcTemplate.update(
        """
insert into authorization_assignments(id,principal_type,principal_reference,role_bundle_id,version_policy,scope_bindings,
  starts_at,ends_at,status,requested_by_user_id,created_at,updated_at,version)
select case when principal='USER' then a.id else gen_random_uuid() end,principal,?,role_id,'FLOATING','{"institution":"INSTITUTION"}',
  starts_at,ends_at,'ACTIVE',?,now(),now(),0
from user_role_assignments a cross join (values ('USER'),('GROUP')) types(principal) where a.id=?
""",
        user.toString(),
        maker,
        id);
    var rows = directAssignments.page(user, Map.of()).items();
    assertThat(rows).hasSize(1);
    assertThat(rows.getFirst().originalOnly()).isFalse();
    governanceService.requestUserChanges(
        user, new UserAssignmentChanges(List.of(), List.of(id)), maker);
    entities.flush();
    entities.clear();
    governanceService.decideApproval(
        pendingApproval("REVOCATION", id).id(), UUID.randomUUID(), true, "Cancel");
    entities.flush();
    assertThat(directAssignments.page(user, Map.of()).items().getFirst().status())
        .isEqualTo("REVOKED");
    assertThat(
            jdbcTemplate.queryForObject(
                "select count(*) from user_role_assignments where id=? and deleted_at is null",
                Integer.class,
                id))
        .isZero();
    assertThat(
            jdbcTemplate.queryForObject(
                "select status from authorization_assignments where principal_type='GROUP' and"
                    + " principal_reference=?",
                String.class,
                user.toString()))
        .isEqualTo("ACTIVE");
  }

  private UUID activeOfficer(UUID user) {
    var id = UUID.randomUUID();
    jdbcTemplate.update(
        """
insert into users(id,keycloak_user_id,username,email,display_name,status,created_at,updated_at,version)
values(?,gen_random_uuid(),?,?,'Officer','ACTIVE',now(),now(),0)
""",
        user,
        user.toString(),
        user + "@example.test");
    jdbcTemplate.update(
        """
insert into user_role_assignments(id,user_id,role_id,starts_at,created_at,updated_at,version)
select ?,?,id,now()-interval '1 day',now(),now(),0
from roles where code='ADMISSIONS_OFFICER'
""",
        id,
        user);
    return id;
  }

  @Test
  void originalDirectRemovalRequiresApprovalAndDoesNotChangeAnotherAccount() {
    var user = UUID.randomUUID();
    var maker = UUID.randomUUID();
    var checker = UUID.randomUUID();
    var id = activeOfficer(user);
    var other = activeOfficer(UUID.randomUUID());
    var controller =
        new zw.ac.uz.emhare.coreidentity.api.controller.AuthorizationRegisterController(
            register, directAssignments);
    var page = controller.directAssignments(user, Map.of());
    assertThat(page.totalElements()).isOne();
    var row = page.items().getFirst();
    assertThat(row.originalOnly()).isTrue();
    assertThat(row.id()).isEqualTo(id);
    assertThat(row.roleName()).isEqualTo("Admissions Officer");
    assertThat(row.scopeBindings()).containsValue("INSTITUTION");
    var changes = new UserAssignmentChanges(List.of(), List.of(), List.of(id));
    assertThatThrownBy(
            () -> governanceService.requestUserChanges(UUID.randomUUID(), changes, maker))
        .isInstanceOf(IllegalArgumentException.class);
    governanceService.requestUserChanges(user, changes, maker);
    entities.flush();
    entities.clear();
    var request = pendingApproval("REVOCATION", id);
    assertThat(controller.directAssignments(user, Map.of()).items().getFirst().pendingAction())
        .isEqualTo("REVOKE_ASSIGNMENT");
    assertThatThrownBy(() -> governanceService.requestUserChanges(user, changes, maker))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> governanceService.decideApproval(request.id(), maker, true, "Self"))
        .isInstanceOf(IllegalStateException.class);
    governanceService.decideApproval(request.id(), checker, false, "Keep");
    entities.flush();
    assertThat(controller.directAssignments(user, Map.of()).items().getFirst().pendingAction())
        .isNull();
    governanceService.requestUserChanges(user, changes, maker);
    entities.flush();
    entities.clear();
    var inspection =
        new UserAccessInspection(
            jdbcTemplate,
            policyService,
            org.mockito.Mockito.mock(
                zw.ac.uz.emhare.coreidentity.integration.KeycloakAuthorizationProjectionClient
                    .class));
    var before = inspection.inspect(user);
    assertThat(before.grants()).isNotEmpty();
    governanceService.decideApproval(
        pendingApproval("REVOCATION", id).id(), checker, true, "Remove");
    entities.flush();
    entities.clear();
    assertThat(inspection.inspect(user).grants()).isEmpty();
    assertThat(inspection.inspect(user).permissionEpoch()).isGreaterThan(before.permissionEpoch());
    assertThat(controller.directAssignments(user, Map.of()).items()).isEmpty();
    assertThat(
            jdbcTemplate.queryForObject(
                "select deleted_by_user_id from user_role_assignments where id=? and ends_at is not"
                    + " null",
                UUID.class,
                id))
        .isEqualTo(checker);
    assertThat(
            jdbcTemplate.queryForObject(
                "select count(*) from user_role_assignments where id=? and deleted_at is null",
                Integer.class,
                other))
        .isOne();
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void oneApprovalRevokesBothCopiesOnlyInTheSelectedScope(boolean sameId) {
    var user = UUID.randomUUID();
    var maker = UUID.randomUUID();
    var checker = UUID.randomUUID();
    var original = activeOfficer(user);
    var managed = sameId ? original : UUID.randomUUID();
    var unit = UUID.randomUUID();
    jdbcTemplate.update(
        """
insert into authorization_assignments(id,principal_type,principal_reference,role_bundle_id,version_policy,scope_bindings,
  starts_at,status,requested_by_user_id,created_at,updated_at,version)
select ?,'USER',?,role_id,'FLOATING','{"institution":"INSTITUTION"}',starts_at,'ACTIVE',?,now(),now(),0
from user_role_assignments where id=?
""",
        managed,
        user.toString(),
        maker,
        original);
    jdbcTemplate.update(
        """
insert into user_role_assignments(id,user_id,role_id,academic_unit_id,starts_at,created_at,updated_at,version)
select gen_random_uuid(),?,id,?,now()-interval '1 day',now(),now(),0 from roles where code='ADMISSIONS_OFFICER'
""",
        user,
        unit);
    var page = directAssignments.page(user, Map.of("size", "1"));
    assertThat(page.totalElements()).isEqualTo(2);
    var rows = directAssignments.page(user, Map.of()).items();
    assertThat(rows).anyMatch(r -> r.id().equals(managed) && !r.originalOnly());
    assertThat(rows).anyMatch(r -> r.scopeBindings().containsValue(unit.toString()));
    governanceService.requestUserChanges(
        user, new UserAssignmentChanges(List.of(), List.of(managed)), maker);
    entities.flush();
    entities.clear();
    governanceService.decideApproval(
        pendingApproval("REVOCATION", managed).id(), checker, true, "Remove");
    entities.flush();
    assertThat(
            jdbcTemplate.queryForObject(
                "select status from authorization_assignments where id=?", String.class, managed))
        .isEqualTo("REVOKED");
    assertThat(
            jdbcTemplate.queryForObject(
                "select academic_unit_id from user_role_assignments where user_id=? and deleted_at"
                    + " is null",
                UUID.class,
                user))
        .isEqualTo(unit);
  }

  @Test
  void inspectionIncludesClassicGrantsAndSkipsIdentityLookupWhenNoGroupIsAssigned() {
    var user = UUID.randomUUID();
    var client =
        org.mockito.Mockito.mock(
            zw.ac.uz.emhare.coreidentity.integration.KeycloakAuthorizationProjectionClient.class);
    var controller =
        new zw.ac.uz.emhare.coreidentity.api.controller.UserAccessInspectionController(
            new UserAccessInspection(jdbcTemplate, policyService, client));
    assertThat(controller.inspect(user).grants()).isEmpty();
    jdbcTemplate.update(
        """
insert into users(id,keycloak_user_id,username,email,display_name,status,created_at,updated_at,version)
values(?,gen_random_uuid(),?,?,'Reader','ACTIVE',now(),now(),0)
""",
        user,
        user.toString(),
        user + "@example.test");
    assertThat(controller.inspect(user).grants()).isEmpty();
    jdbcTemplate.update(
        """
insert into user_role_assignments(id,user_id,role_id,starts_at,created_at,updated_at,version)
select gen_random_uuid(),?,id,now()-interval '1 day',now(),now(),0
from roles where code='ADMISSIONS_OFFICER'
""",
        user);
    assertThat(controller.inspect(user).grants()).isNotEmpty();
    org.mockito.Mockito.verifyNoInteractions(client);
  }

  @Test
  void onlyActiveStaffWithCaseAccessAreListedOnceInNameOrderAndLimitedToFive() {
    var caller = UUID.randomUUID();
    for (int i = 0; i < 8; i++) {
      var user = UUID.randomUUID();
      jdbcTemplate.update(
          """
insert into users(id,keycloak_user_id,username,email,display_name,status,created_at,updated_at,version)
values (?,?,?,?,?, 'ACTIVE',now(),now(),0)
""",
          user,
          i == 7 ? caller : UUID.randomUUID(),
          user.toString(),
          "officer" + i + "@example.test",
          "Officer " + (i == 3 ? 2 : i));
      jdbcTemplate.update(
          """
insert into user_role_assignments(id,user_id,role_id,starts_at,created_at,updated_at,version)
select gen_random_uuid(),?,id,now() + cast(? as interval),now(),now(),0
from roles where code='ADMISSIONS_OFFICER'
""",
          user,
          i == 0 ? "1 day" : "-1 day");
      if (i == 1) jdbcTemplate.update("update users set status='INVITED' where id=?", user);
    }
    assertThat(admissionsStaff(caller, "task=OFFER", 200))
        .isEqualTo(
            "[\"Officer 2 (officer2@example.test)\",\"Officer 2 (officer3@example.test)\","
                + "\"Officer 4 (officer4@example.test)\",\"Officer 5 (officer5@example.test)\","
                + "\"Officer 6 (officer6@example.test)\"]");
    admissionsStaff(caller, "task=UNKNOWN", 400);
    admissionsStaff(UUID.randomUUID(), "task=OFFER", 403);
  }

  @Test
  void migratesTheApplicantRoleAsSelfServiceAccess() {
    String applicantScopeType =
        jdbcTemplate.queryForObject(
            """
            SELECT scope_slot.scope_type
            FROM authorization_role_scope_slots scope_slot
            JOIN authorization_role_versions role_version
              ON role_version.id = scope_slot.role_version_id
            JOIN authorization_role_bundles role_bundle
              ON role_bundle.id = role_version.role_bundle_id
            WHERE role_bundle.code = 'APPLICANT'
              AND role_version.version_number = 1
            """,
            String.class);

    assertThat(applicantScopeType).isEqualTo("SELF");
  }

  @Test
  void publishesAndApprovesMixedRole_thenCombinesDirectUserAndGroupAssignments() {
    governanceService.registerCapabilityManifest(
        new CapabilityManifestCommand(
            "ADMISSIONS",
            "decision-scopes",
            List.of(
                new CapabilityDefinition(
                    "ADMISSIONS_DECISION_MAKE",
                    "Make admission decisions",
                    "Make admission decisions",
                    AuthorizationRiskLevel.CRITICAL,
                    Set.of(
                        AuthorizationScopeType.INSTITUTION, AuthorizationScopeType.ACADEMIC_UNIT)),
                new CapabilityDefinition(
                    "ADMISSIONS_APPLICATION_REVIEW",
                    "Review",
                    "Review applications",
                    AuthorizationRiskLevel.STANDARD,
                    Set.of(AuthorizationScopeType.INSTITUTION)),
                new CapabilityDefinition(
                    "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
                    "Recommend",
                    "Recommend admission",
                    AuthorizationRiskLevel.STANDARD,
                    Set.of(AuthorizationScopeType.ACADEMIC_UNIT)))));
    UUID makerId = UUID.randomUUID();
    UUID checkerId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    UUID facultyId = UUID.randomUUID();
    String groupPath = "/faculties/engineering/admissions";
    AuthorizationRoleBundleSummary role =
        governanceService.createRoleBundle(
            new CreateRoleBundleCommand(
                "POSTGRES_MIXED_ADMISSIONS",
                "PostgreSQL mixed admissions",
                "Integration-test role",
                false,
                "Initial integration-test version",
                List.of(
                    new ScopeSlotCommand(
                        "institution",
                        AuthorizationScopeType.INSTITUTION,
                        true,
                        "Institution review"),
                    new ScopeSlotCommand(
                        "faculty",
                        AuthorizationScopeType.ACADEMIC_UNIT,
                        true,
                        "Faculty recommendation")),
                List.of(
                    new CapabilityGrantCommand("ADMISSIONS_APPLICATION_REVIEW", "institution"),
                    new CapabilityGrantCommand("ADMISSIONS_DECISION_MAKE", "faculty"),
                    new CapabilityGrantCommand("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND", "faculty"))));
    UUID versionId = role.versions().getFirst().id();
    AuthorizationApprovalSummary publication =
        governanceService.submitRoleVersion(versionId, makerId);
    assertThat(role.versions().getFirst().grants())
        .extracting(AuthorizationCapabilityGrantSummary::serviceCode)
        .containsOnly("ADMISSIONS");
    assertThat(publication.requestSnapshot())
        .containsEntry("reason", "Initial integration-test version");
    governanceService.decideApproval(publication.id(), checkerId, true, "Reviewed definition");

    AuthorizationAssignmentSummary userAssignment =
        governanceService.requestAssignment(
            new CreateAssignmentCommand(
                AuthorizationPrincipalType.USER,
                userId.toString(),
                role.id(),
                null,
                AuthorizationVersionPolicy.FLOATING,
                Map.of("institution", "INSTITUTION", "faculty", facultyId.toString()),
                Instant.parse("2026-09-01T00:00:00Z"),
                null),
            makerId);
    approveAssignment(userAssignment.id(), checkerId);

    AuthorizationAssignmentSummary groupAssignment =
        governanceService.requestAssignment(
            new CreateAssignmentCommand(
                AuthorizationPrincipalType.GROUP,
                groupPath,
                role.id(),
                null,
                AuthorizationVersionPolicy.FLOATING,
                Map.of("institution", "INSTITUTION", "faculty", facultyId.toString()),
                Instant.parse("2026-09-01T00:00:00Z"),
                null),
            makerId);
    approveAssignment(groupAssignment.id(), checkerId);

    assertThat(governanceService.listAssignments(AuthorizationPrincipalType.GROUP, groupPath))
        .singleElement()
        .extracting(AuthorizationAssignmentSummary::status)
        .isEqualTo("ACTIVE");

    var subject = UUID.randomUUID();
    jdbcTemplate.update(
        """
insert into users(id,keycloak_user_id,username,email,display_name,status,created_at,updated_at,version)
values(?,?,?,?,'Admissions test','ACTIVE',now(),now(),0)
""",
        userId,
        subject,
        subject.toString(),
        subject + "@example.test");
    var caller =
        org.springframework.security.oauth2.jwt.Jwt.withTokenValue("fixture")
            .header("alg", "none")
            .subject(subject.toString())
            .build();
    assertThat(permissionSource.userPermissions(caller))
        .containsExactly("ADMISSIONS_APPLICATION_REVIEW");
    assertThat(permissionSource.userPermissionsAcrossScopes(caller))
        .containsExactlyInAnyOrder(
            "ADMISSIONS_DECISION_MAKE",
            "ADMISSIONS_APPLICATION_REVIEW",
            "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND");

    String staffLabel = "[\"Admissions test (" + subject + "@example.test)\"]";
    assertThat(admissionsStaff(subject, "task=ADMISSION_DECISION&unit=" + facultyId, 200))
        .isEqualTo(staffLabel);
    assertThat(admissionsStaff(subject, "task=ADMISSION_DECISION&unit=" + UUID.randomUUID(), 200))
        .isEqualTo("[]");
    assertThat(admissionsStaff(subject, "task=ADMISSION_DECISION", 200)).isEqualTo("[]");
    var reviewQuery = "task=ACADEMIC_REVIEW&unit=" + facultyId;
    assertThat(admissionsStaff(subject, reviewQuery, 200)).isEqualTo(staffLabel);
    assertThat(admissionsStaff(subject, reviewQuery + "&claimant=" + userId, 200))
        .isEqualTo(staffLabel);
    assertThat(admissionsStaff(subject, reviewQuery + "&claimant=" + UUID.randomUUID(), 200))
        .isEqualTo("[]");
    assertThat(admissionsStaff(subject, "task=ACADEMIC_REVIEW&unit=" + UUID.randomUUID(), 200))
        .isEqualTo("[]");
    assertThat(admissionsStaff(subject, "task=ACADEMIC_REVIEW", 200)).isEqualTo("[]");
    assertThat(admissionsStaff(subject, "task=VERIFICATION", 200)).isEqualTo(staffLabel);

    var row =
        register.roles(Map.of("summary", "true", "ids", role.id().toString())).items().getFirst();
    assertThat(row.permissionCount()).isEqualTo(3);
    assertThat(row.userCount()).isEqualTo(1);
    var keycloak =
        org.mockito.Mockito.mock(
            zw.ac.uz.emhare.coreidentity.integration.KeycloakAuthorizationProjectionClient.class);
    org.mockito.Mockito.when(keycloak.userGroupPaths(subject)).thenReturn(Set.of(groupPath));
    var inspection =
        new UserAccessInspection(jdbcTemplate, policyService, keycloak).inspect(userId);
    assertThat(inspection.grants())
        .extracting(UserAccessInspection.Permission::groupPath)
        .contains(groupPath, (String) null);
    assertThat(inspection.grants())
        .extracting(UserAccessInspection.Permission::roleName)
        .containsOnly(role.name());
    assertThat(inspection.grants())
        .extracting(UserAccessInspection.Permission::permissionName)
        .doesNotContainNull();
    EffectiveAccessSummary access = policyService.effectiveAccess(userId, Set.of(groupPath));

    assertThat(access.capabilityCodes())
        .contains("ADMISSIONS_APPLICATION_REVIEW", "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND");
    assertThat(
            access.allows(
                "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
                AuthorizationScopeType.ACADEMIC_UNIT,
                facultyId))
        .isTrue();
    assertThat(
            access.allows(
                "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
                AuthorizationScopeType.ACADEMIC_UNIT,
                UUID.randomUUID()))
        .isFalse();
    assertThat(access.grants())
        .extracting(EffectiveCapabilityGrant::assignmentId)
        .contains(userAssignment.id(), groupAssignment.id());
    assertThat(access.permissionEpoch()).isEqualTo(2);
    assertThat(governanceService.listSyncEvents())
        .filteredOn(
            event ->
                role.id().equals(event.aggregateId())
                    || userAssignment.id().equals(event.aggregateId())
                    || groupAssignment.id().equals(event.aggregateId()))
        .extracting(event -> event.actionCode())
        // ADR-0023: creation projects the client role; publishing projects it again with its
        // permissions as Keycloak composites.
        .containsExactlyInAnyOrder(
            "UPSERT_CLIENT_ROLE",
            "UPSERT_CLIENT_ROLE",
            "SET_ROLE_PERMISSIONS",
            "ASSIGN_CLIENT_ROLE",
            "ASSIGN_CLIENT_ROLE");
  }

  @Test
  void registersVersionedServiceManifestAndRetiresCapabilitiesMissingFromTheNextManifest() {
    CapabilityDefinition review =
        new CapabilityDefinition(
            "TEST_APPLICATION_REVIEW",
            "TEST APPLICATION REVIEW",
            "Integration-test semantic capability",
            AuthorizationRiskLevel.ELEVATED,
            Set.of(AuthorizationScopeType.INSTITUTION),
            List.of(
                new AuthorizationPermissionGroup("TEST_SERVICE_REPORTS", "Reports"),
                new AuthorizationPermissionGroup("TEST_SERVICE_APPLICATIONS", "Applications")));
    CapabilityDefinition recommend = capabilityDefinition("TEST_APPLICATION_RECOMMEND");

    List<AuthorizationCapabilitySummary> initial =
        governanceService.registerCapabilityManifest(
            new CapabilityManifestCommand(" test-service ", "1", List.of(review, recommend)));
    assertThat(initial)
        .filteredOn(capability -> capability.serviceCode().equals("TEST_SERVICE"))
        .extracting(AuthorizationCapabilitySummary::code)
        .containsExactly("TEST_APPLICATION_RECOMMEND", "TEST_APPLICATION_REVIEW");

    List<AuthorizationCapabilitySummary> refreshed =
        governanceService.registerCapabilityManifest(
            new CapabilityManifestCommand("TEST_SERVICE", "2", List.of(review)));
    assertThat(refreshed)
        .filteredOn(capability -> capability.code().equals("TEST_APPLICATION_REVIEW"))
        .singleElement()
        .satisfies(
            capability -> {
              assertThat(capability.assignable()).isTrue();
              assertThat(capability.manifestVersion()).isEqualTo("2");
              assertThat(capability.groups())
                  .extracting(AuthorizationPermissionGroup::code)
                  .containsExactly("TEST_SERVICE_APPLICATIONS", "TEST_SERVICE_REPORTS");
            });
    assertThat(refreshed)
        .filteredOn(capability -> capability.code().equals("TEST_APPLICATION_RECOMMEND"))
        .singleElement()
        .extracting(AuthorizationCapabilitySummary::assignable)
        .isEqualTo(false);

    assertThatThrownBy(
            () ->
                governanceService.registerCapabilityManifest(
                    new CapabilityManifestCommand("TEST_SERVICE", "3", List.of())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("cannot be empty");
    assertThatThrownBy(
            () ->
                governanceService.registerCapabilityManifest(
                    new CapabilityManifestCommand("TEST_SERVICE", "3", List.of(review, review))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("unique");
    assertThatThrownBy(
            () ->
                governanceService.registerCapabilityManifest(
                    new CapabilityManifestCommand("OTHER_SERVICE", "1", List.of(review))))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("owned by TEST_SERVICE");
  }

  @Test
  void versionsRolesAndValidatesHypotheticalScopeBindings() {
    UUID makerId = UUID.randomUUID();
    UUID checkerId = UUID.randomUUID();
    UUID facultyId = UUID.randomUUID();
    AuthorizationRoleBundleSummary role = createMixedRole("SIMULATION_ROLE");
    UUID publishedVersionId = publishRole(role, makerId, checkerId);

    List<EffectiveCapabilityGrant> hypothetical =
        governanceService.hypotheticalGrants(
            role.id(), null, Map.of("faculty", facultyId.toString()));
    assertThat(hypothetical)
        .extracting(EffectiveCapabilityGrant::capabilityCode)
        .containsExactlyInAnyOrder(
            "ADMISSIONS_APPLICATION_REVIEW", "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND");
    assertThat(hypothetical)
        .filteredOn(grant -> grant.scopeType() == AuthorizationScopeType.INSTITUTION)
        .singleElement()
        .extracting(EffectiveCapabilityGrant::scopeId)
        .isNull();
    assertThat(hypothetical)
        .filteredOn(grant -> grant.scopeType() == AuthorizationScopeType.ACADEMIC_UNIT)
        .singleElement()
        .extracting(EffectiveCapabilityGrant::scopeId)
        .isEqualTo(facultyId);

    assertThatThrownBy(
            () -> governanceService.hypotheticalGrants(role.id(), publishedVersionId, Map.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("faculty");
    assertThatThrownBy(
            () ->
                governanceService.hypotheticalGrants(
                    role.id(), publishedVersionId, Map.of("faculty", "not-a-uuid")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("valid identifier");
    assertThat(
            governanceService.hypotheticalGrants(
                role.id(), publishedVersionId, Map.of("faculty", "SELF")))
        .filteredOn(grant -> grant.scopeType() == AuthorizationScopeType.ACADEMIC_UNIT)
        .singleElement()
        .extracting(EffectiveCapabilityGrant::scopeId)
        .isNull();

    AuthorizationRoleVersionSummary secondVersion =
        governanceService.createRoleVersion(
            role.id(),
            new CreateRoleVersionCommand(
                "Second immutable version", mixedScopeSlots(), mixedCapabilityGrants()));
    assertThat(secondVersion.versionNumber()).isEqualTo(2);
    assertThat(governanceService.getRoleBundle(role.id()).versions())
        .extracting(AuthorizationRoleVersionSummary::versionNumber)
        .containsExactly(1);
    var legacy = register.roles(Map.of("ids", role.id().toString())).items().getFirst();
    assertThat(legacy.versions())
        .extracting(AuthorizationRoleVersionSummary::versionNumber)
        .containsExactly(2, 1);
    assertThat(legacy.versions().getFirst().grants()).isNotEmpty();
    assertThat(register.roles(Map.of("search", "none-matching-role")).items()).isEmpty();
    var history =
        new zw.ac.uz.emhare.coreidentity.api.controller.AuthorizationRegisterController(
            register, directAssignments);
    var newest = history.versions(role.id(), Map.of("size", "1"));
    assertThat(newest.totalElements()).isEqualTo(2);
    assertThat(newest.items().getFirst().versionNumber()).isEqualTo(2);
    assertThat(newest.items().getFirst().grants()).isEmpty();
    var old = history.versions(role.id(), Map.of("size", "1", "page", "1"));
    assertThat(old.items().getFirst().versionNumber()).isOne();
    var filtered =
        history.versions(
            role.id(),
            Map.of(
                "search", "Second immutable", "filter.status", "DRAFT", "sort", "versionNumber"));
    assertThat(filtered.items()).isEqualTo(newest.items());
    var chosen = Map.of("ids", secondVersion.id().toString(), "size", "1");
    assertThatThrownBy(() -> history.versions(role.id(), Map.of("detail", "true")))
        .isInstanceOf(IllegalArgumentException.class);
    var edit = history.versions(role.id(), chosen).items().getFirst();
    assertThat(edit.grants()).isNotEmpty();
    assertThat(edit.scopeSlots()).isNotEmpty();
    assertThat(history.versions(UUID.randomUUID(), chosen).items()).isEmpty();
    assertThat(
            history
                .versions(
                    role.id(),
                    Map.of("ids", secondVersion.id().toString(), "published", "true", "size", "1"))
                .items())
        .isEmpty();

    assertThatThrownBy(() -> createMixedRole("SIMULATION_ROLE"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("already exists");
    AuthorizationRoleBundleSummary unpublished = createMixedRole("UNPUBLISHED_SIMULATION_ROLE");
    assertThatThrownBy(() -> governanceService.hypotheticalGrants(unpublished.id(), null, Map.of()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("no version");
    AuthorizationRoleBundleSummary other = createMixedRole("OTHER_SIMULATION_ROLE");
    UUID otherVersionId = publishRole(other, makerId, checkerId);
    assertThatThrownBy(
            () ->
                governanceService.hypotheticalGrants(
                    role.id(), otherVersionId, Map.of("faculty", facultyId.toString())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("does not belong");
  }

  @Test
  void rejectsInvalidRoleDefinitionsAndIncompleteSubmission() {
    assertThatThrownBy(
            () ->
                governanceService.createRoleBundle(
                    new CreateRoleBundleCommand(
                        "INCOMPLETE_ROLE",
                        "Incomplete role",
                        null,
                        false,
                        "No grants yet",
                        List.of(),
                        List.of())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("scope slot");

    assertThatThrownBy(
            () ->
                governanceService.createRoleBundle(
                    new CreateRoleBundleCommand(
                        "UNKNOWN_CAPABILITY_ROLE",
                        "Unknown capability role",
                        null,
                        false,
                        "Invalid capability",
                        List.of(
                            new ScopeSlotCommand(
                                "institution", AuthorizationScopeType.INSTITUTION, true, null)),
                        List.of(
                            new CapabilityGrantCommand(
                                "NOT_REGISTERED_CAPABILITY", "institution")))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("not registered");

    assertThatThrownBy(
            () ->
                governanceService.createRoleBundle(
                    new CreateRoleBundleCommand(
                        "UNKNOWN_SCOPE_ROLE",
                        "Unknown scope role",
                        null,
                        false,
                        "Invalid scope",
                        List.of(
                            new ScopeSlotCommand(
                                "institution", AuthorizationScopeType.INSTITUTION, true, null)),
                        List.of(
                            new CapabilityGrantCommand(
                                "ADMISSIONS_APPLICATION_REVIEW", "missing")))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("unknown scope slot");
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void persistsSysadminSelfDecisionsForRolePublication(boolean approve) {
    UUID maker = UUID.randomUUID();
    var role = createMixedRole("SELF_DECISION_" + approve);
    var pending = governanceService.submitRoleVersion(role.versions().getFirst().id(), maker);
    asRealmUser(
        maker,
        "system-admin",
        () -> {
          var decision =
              governanceService.decideApproval(
                  pending.id(), maker, approve, "Reviewed the grant scopes");
          assertThat(decision.status()).isEqualTo(approve ? "APPROVED" : "REJECTED");
          assertThat(decision.decidedByUserId()).isEqualTo(maker);
          entities.flush();
          assertThat(
                  jdbcTemplate.queryForObject(
                      "SELECT sysadmin_decisions ->> 'decision' FROM"
                          + " authorization_approval_requests WHERE id = ?",
                      String.class,
                      pending.id()))
              .isEqualTo(maker.toString());
        });
  }

  @ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource({
    "true,system-admin,ACTIVE",
    "true,registrar,PENDING_APPROVAL",
    "false,system-admin,PENDING_APPROVAL"
  })
  void autoApprovalDuringProvisioningNeedsBothConfigurationAndTheSysadminRole(
      boolean automatic, String realmRole, String expectedStatus) {
    var administrator = UUID.randomUUID();
    var principal = UUID.randomUUID();
    var role =
        governanceService.createRoleBundle(
            new CreateRoleBundleCommand(
                "PROVISIONING_DECISION",
                "Provisioning decision",
                "Test scoped role",
                false,
                "Initial version",
                List.of(
                    new ScopeSlotCommand(
                        "institution", AuthorizationScopeType.INSTITUTION, true, null)),
                List.of(new CapabilityGrantCommand("CORE_INSTITUTION_READ", "institution"))));
    publishRole(role, administrator, UUID.randomUUID());
    governanceService.configureSelfApproval(automatic);
    try {
      asRealmUser(
          administrator,
          realmRole,
          () ->
              governanceService.assignDuringProvisioning(
                  principal, role.id(), null, null, Instant.now(), administrator));
      assertThat(
              governanceService.listAssignments(
                  AuthorizationPrincipalType.USER, principal.toString()))
          .singleElement()
          .extracting(AuthorizationAssignmentSummary::status)
          .isEqualTo(expectedStatus);
    } finally {
      governanceService.configureSelfApproval(false);
    }
  }

  @Test
  void rejectsAndRevokesAssignmentsThroughIndependentMakerCheckerDecisions() {
    UUID makerId = UUID.randomUUID();
    UUID checkerId = UUID.randomUUID();
    UUID roleRejectCheckerId = UUID.randomUUID();
    AuthorizationRoleBundleSummary rejectedRole = createMixedRole("REJECTED_ROLE");
    AuthorizationApprovalSummary roleApproval =
        governanceService.submitRoleVersion(rejectedRole.versions().getFirst().id(), makerId);
    AuthorizationApprovalSummary rejectedPublication =
        governanceService.decideApproval(
            roleApproval.id(), roleRejectCheckerId, false, "Definition needs work");
    assertThat(rejectedPublication.status()).isEqualTo("REJECTED");

    AuthorizationRoleBundleSummary role = createMixedRole("REVOCATION_ROLE");
    publishRole(role, makerId, checkerId);
    AuthorizationAssignmentSummary rejectedAssignment =
        requestFloatingAssignment(role, UUID.randomUUID(), makerId);
    AuthorizationApprovalSummary rejectedAssignmentRequest =
        pendingApproval("ASSIGNMENT", rejectedAssignment.id());
    governanceService.decideApproval(
        rejectedAssignmentRequest.id(), checkerId, false, "Wrong academic unit");
    assertThat(
            governanceService.listAssignments(
                AuthorizationPrincipalType.USER, rejectedAssignment.principalReference()))
        .singleElement()
        .extracting(AuthorizationAssignmentSummary::status)
        .isEqualTo("REJECTED");

    AuthorizationAssignmentSummary activeAssignment =
        requestFloatingAssignment(role, UUID.randomUUID(), makerId);
    AuthorizationApprovalSummary activation = pendingApproval("ASSIGNMENT", activeAssignment.id());
    governanceService.decideApproval(activation.id(), checkerId, true, "Assignment verified");
    AuthorizationApprovalSummary revocation =
        governanceService.requestRevocation(activeAssignment.id(), makerId);
    assertThatThrownBy(
            () -> governanceService.decideApproval(revocation.id(), makerId, true, "Self approve"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("different administrator");
    AuthorizationApprovalSummary approvedRevocation =
        governanceService.decideApproval(revocation.id(), checkerId, true, "Access removed");
    assertThat(approvedRevocation.status()).isEqualTo("APPROVED");
    assertThat(
            governanceService.listAssignments(
                AuthorizationPrincipalType.USER, activeAssignment.principalReference()))
        .singleElement()
        .extracting(AuthorizationAssignmentSummary::status)
        .isEqualTo("REVOKED");
    assertThat(governanceService.listSyncEvents())
        .filteredOn(event -> event.aggregateId().equals(activeAssignment.id()))
        .extracting(AuthorizationSyncSummary::actionCode)
        .contains("ASSIGN_CLIENT_ROLE", "REMOVE_CLIENT_ROLE");
    assertThatThrownBy(() -> governanceService.requestRevocation(activeAssignment.id(), makerId))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("active assignment");
  }

  @Test
  void retriesPendingProjectionAndRejectsUnknownSynchronizationEvent() {
    UUID makerId = UUID.randomUUID();
    UUID checkerId = UUID.randomUUID();
    AuthorizationRoleBundleSummary role = createMixedRole("SYNC_RETRY_ROLE");
    publishRole(role, makerId, checkerId);
    AuthorizationSyncSummary pending =
        governanceService.listSyncEvents().stream()
            .filter(event -> event.aggregateId().equals(role.id()))
            .findFirst()
            .orElseThrow();

    assertThat(governanceService.retrySync(pending.id()).status()).isEqualTo("PENDING");
    assertThatThrownBy(() -> governanceService.retrySync(UUID.randomUUID()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("not found");
  }

  @Test
  void inlineChangesStayPendingAndEditsRequireOneDecisionForTheOriginalAssignment() {
    var maker = UUID.randomUUID();
    var checker = UUID.randomUUID();
    var user = UUID.randomUUID();
    var role = createMixedRole("INLINE_CHANGES");
    publishRole(role, maker, checker);
    var initial = requestFloatingAssignment(role, user, maker);
    var remove = requestFloatingAssignment(role, user, maker);
    approveAssignment(initial.id(), checker);
    approveAssignment(remove.id(), checker);
    var expiry = Instant.now().plusSeconds(3600).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
    var updated = Map.of("institution", "INSTITUTION", "faculty", UUID.randomUUID().toString());
    var added = Map.of("institution", "INSTITUTION", "faculty", UUID.randomUUID().toString());
    var edit = new Selection(initial.id(), role.id(), updated, expiry);
    var create = new Selection(null, role.id(), added, null);
    var changes = new UserAssignmentChanges(List.of(edit, create), List.of(remove.id()));
    governanceService.requestUserChanges(user, changes, maker);
    entities.flush();
    entities.clear();
    var rows = governanceService.listAssignments(AuthorizationPrincipalType.USER, user.toString());
    assertThat(rows).hasSize(3);
    assertThat(
            register
                .assignments(AuthorizationPrincipalType.USER, user.toString(), Map.of())
                .items())
        .extracting(AuthorizationAssignmentSummary::pendingAction)
        .containsExactlyInAnyOrder("EDIT_ASSIGNMENT", "REVOKE_ASSIGNMENT", "ACTIVATE_ASSIGNMENT");
    assertThatThrownBy(() -> governanceService.requestUserChanges(user, changes, maker))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(rows)
        .filteredOn(a -> a.id().equals(initial.id()))
        .singleElement()
        .satisfies(a -> assertThat(a.scopeBindings()).isEqualTo(initial.scopeBindings()));
    assertThat(rows)
        .filteredOn(a -> a.scopeBindings().equals(added))
        .singleElement()
        .satisfies(a -> assertThat(a.status()).isEqualTo("PENDING_APPROVAL"));
    var approval = pendingApproval("ASSIGNMENT", initial.id());
    assertThat(approval.actionCode()).isEqualTo("EDIT_ASSIGNMENT");
    governanceService.decideApproval(approval.id(), checker, true, "Reviewed");
    governanceService.decideApproval(
        pendingApproval("REVOCATION", remove.id()).id(), checker, true, "Reviewed");
    entities.flush();
    entities.clear();
    var after = governanceService.listAssignments(AuthorizationPrincipalType.USER, user.toString());
    assertThat(after)
        .filteredOn(a -> a.id().equals(initial.id()))
        .singleElement()
        .satisfies(
            a -> {
              assertThat(a.endsAt()).isEqualTo(expiry);
              assertThat(a.scopeBindings()).isEqualTo(updated);
            });
    assertThat(after)
        .filteredOn(a -> a.id().equals(remove.id()))
        .singleElement()
        .satisfies(a -> assertThat(a.status()).isEqualTo("REVOKED"));
    governanceService.requestUserChanges(
        user,
        new UserAssignmentChanges(
            List.of(new Selection(initial.id(), role.id(), initial.scopeBindings(), null)),
            List.of()),
        maker);
    governanceService.decideApproval(
        pendingApproval("ASSIGNMENT", initial.id()).id(), checker, false, "Declined");
    assertThat(governanceService.listAssignments(AuthorizationPrincipalType.USER, user.toString()))
        .filteredOn(a -> a.id().equals(initial.id()))
        .singleElement()
        .satisfies(a -> assertThat(a.scopeBindings()).isEqualTo(updated));
  }

  @Test
  void inlineRequestsRejectOtherUsersAndDuplicateOrInvalidScopes() {
    var maker = UUID.randomUUID();
    var checker = UUID.randomUUID();
    var user = UUID.randomUUID();
    var role = createMixedRole("INLINE_VALIDATION");
    var unpublished = createMixedRole("NOT_PUBLISHED");
    publishRole(role, maker, checker);
    var pinned =
        governanceService.requestAssignment(
            new CreateAssignmentCommand(
                AuthorizationPrincipalType.USER,
                user.toString(),
                role.id(),
                role.versions().getFirst().id(),
                AuthorizationVersionPolicy.PINNED,
                Map.of("institution", "INSTITUTION", "faculty", UUID.randomUUID().toString()),
                null,
                null),
            maker);
    var extend =
        new UserAssignmentChanges(
            List.of(new Selection(pinned.id(), role.id(), pinned.scopeBindings(), null)),
            List.of());
    assertThatThrownBy(() -> governanceService.requestUserChanges(user, extend, maker))
        .isInstanceOf(IllegalArgumentException.class);
    approveAssignment(pinned.id(), checker);
    governanceService.requestUserChanges(user, extend, maker);
    approveAssignment(pinned.id(), checker);
    var initial = requestFloatingAssignment(role, user, maker);
    approveAssignment(initial.id(), checker);
    assertThatThrownBy(
            () ->
                governanceService.requestUserChanges(
                    UUID.randomUUID(),
                    new UserAssignmentChanges(List.of(), List.of(initial.id())),
                    maker))
        .isInstanceOf(IllegalArgumentException.class);
    for (var invalid :
        List.of(
            new Selection(null, role.id(), initial.scopeBindings(), null),
            new Selection(initial.id(), unpublished.id(), initial.scopeBindings(), null),
            new Selection(null, unpublished.id(), initial.scopeBindings(), null),
            new Selection(initial.id(), role.id(), Map.of("institution", "INSTITUTION"), null),
            new Selection(initial.id(), role.id(), initial.scopeBindings(), Instant.EPOCH),
            new Selection(
                null,
                role.id(),
                Map.of(
                    "faculty",
                    UUID.randomUUID().toString(),
                    "institution",
                    "INSTITUTION",
                    "extra",
                    "SELF"),
                null))) {
      assertThatThrownBy(
              () ->
                  governanceService.requestUserChanges(
                      user, new UserAssignmentChanges(List.of(invalid), List.of()), maker))
          .isInstanceOf(IllegalArgumentException.class);
    }
  }

  @Test
  void rejectsRepeatedRemovalAndConflictingPendingAssignments() {
    var maker = UUID.randomUUID();
    var checker = UUID.randomUUID();
    var user = UUID.randomUUID();
    var role = createMixedRole("INLINE_CONFLICT");
    publishRole(role, maker, checker);
    var first = requestFloatingAssignment(role, user, maker);
    approveAssignment(first.id(), checker);
    var second = requestFloatingAssignment(role, user, maker);
    var duplicate = new Selection(null, role.id(), second.scopeBindings(), null);
    var attempt = new UserAssignmentChanges(List.of(duplicate), List.of());
    assertThatThrownBy(() -> governanceService.requestUserChanges(user, attempt, maker))
        .isInstanceOf(IllegalArgumentException.class);
    governanceService.decideApproval(
        pendingApproval("ASSIGNMENT", second.id()).id(), checker, false, "Rejected");
    governanceService.requestUserChanges(user, attempt, maker);
    var repeated = new UserAssignmentChanges(List.of(), List.of(first.id(), first.id()));
    assertThatThrownBy(() -> governanceService.requestUserChanges(user, repeated, maker))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void acceptsTheInlinePortalContractThroughTheSecuredUserEndpoint() throws Exception {
    var maker = UUID.randomUUID();
    var role = createMixedRole("INLINE_CONTRACT");
    publishRole(role, maker, UUID.randomUUID());
    var account =
        identity.registerUser(
            new zw.ac.uz.emhare.coreidentity.rbac.application.command.RegisterUserCommand(
                UUID.randomUUID(), "contract", "contract@example.test", "Before"));
    var token =
        org.springframework.security.oauth2.jwt.Jwt.withTokenValue("fixture")
            .header("alg", "test")
            .subject(maker.toString())
            .build();
    var auth =
        new org.springframework.security.oauth2.server.resource.authentication
            .JwtAuthenticationToken(
            token,
            org.springframework.security.core.authority.AuthorityUtils.createAuthorityList(
                "PERM_CORE_USER_MANAGE", "PERM_CORE_AUTHORIZATION_ASSIGN"));
    var previous = org.springframework.security.core.context.SecurityContextHolder.getContext();
    var context =
        org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
    context.setAuthentication(auth);
    org.springframework.security.core.context.SecurityContextHolder.setContext(context);
    try {
      var mvc =
          org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(webContext)
              .build();
      var json =
          """
{"profile":{"displayName":"After","phoneNumber":"","status":"INVITED"},
 "changes":{"selections":[{"roleBundleId":"%s","scopeBindings":{"institution":"INSTITUTION","faculty":"%s"},"endsAt":null}],"removals":[]}}
"""
              .formatted(role.id(), UUID.randomUUID());
      mvc.perform(
              org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                      "/api/core/users/{id}/access-changes", account.id())
                  .principal(auth)
                  .contentType("application/json")
                  .content(json))
          .andExpect(status().isOk());
      entities.flush();
      entities.clear();
      assertThat(identity.userSummary(account.id()).displayName()).isEqualTo("After");
      assertThat(
              governanceService.listAssignments(
                  AuthorizationPrincipalType.USER, account.id().toString()))
          .singleElement()
          .satisfies(a -> assertThat(a.status()).isEqualTo("PENDING_APPROVAL"));
    } finally {
      org.springframework.security.core.context.SecurityContextHolder.setContext(previous);
    }
  }

  @Test
  @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
  void failureInALaterRowRollsBackBothProfileAndEarlierRoleRequests() {
    var maker = UUID.randomUUID();
    var user =
        identity.registerUser(
            new zw.ac.uz.emhare.coreidentity.rbac.application.command.RegisterUserCommand(
                UUID.randomUUID(), "rollback", "rollback@example.test", "Original"));
    var applicant =
        register.roles(Map.of("search", "APPLICANT", "summary", "true")).items().stream()
            .filter(r -> r.code().equals("APPLICANT"))
            .findFirst()
            .orElseThrow();
    var definition =
        register
            .versions(applicant.id(), Map.of("size", "1", "published", "true", "detail", "true"))
            .items()
            .getFirst();
    var scope =
        definition.scopeSlots().stream()
            .collect(
                java.util.stream.Collectors.toMap(
                    AuthorizationScopeSlotSummary::slotKey, slot -> "SELF"));
    var changes =
        new UserAssignmentChanges(
            List.of(
                new Selection(null, applicant.id(), scope, null),
                new Selection(null, UUID.randomUUID(), scope, null)),
            List.of());
    var update =
        new zw.ac.uz.emhare.coreidentity.rbac.application.command.UpdateUserCommand(
            "Changed", null, zw.ac.uz.emhare.coreidentity.rbac.domain.model.UserStatus.INVITED);
    assertThatThrownBy(() -> identity.updateUserAccess(user.id(), update, changes, maker))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("not found");
    assertThat(identity.userSummary(user.id()).displayName()).isEqualTo("Original");
    assertThat(
            governanceService.listAssignments(
                AuthorizationPrincipalType.USER, user.id().toString()))
        .isEmpty();
  }

  private void approveAssignment(UUID assignmentId, UUID checkerId) {
    AuthorizationApprovalSummary approval =
        governanceService.listPendingApprovals().stream()
            .filter(request -> "ASSIGNMENT".equals(request.targetType()))
            .filter(request -> assignmentId.equals(request.targetId()))
            .findFirst()
            .orElseThrow();
    governanceService.decideApproval(approval.id(), checkerId, true, "Reviewed assignment");
  }

  private AuthorizationRoleBundleSummary createMixedRole(String code) {
    return governanceService.createRoleBundle(
        new CreateRoleBundleCommand(
            code,
            code.replace('_', ' '),
            "Integration-test governed role",
            false,
            "Initial version",
            mixedScopeSlots(),
            mixedCapabilityGrants()));
  }

  private List<ScopeSlotCommand> mixedScopeSlots() {
    return List.of(
        new ScopeSlotCommand(
            "institution", AuthorizationScopeType.INSTITUTION, true, "Institution-wide review"),
        new ScopeSlotCommand(
            "faculty", AuthorizationScopeType.ACADEMIC_UNIT, true, "Faculty recommendation"));
  }

  private List<CapabilityGrantCommand> mixedCapabilityGrants() {
    return List.of(
        new CapabilityGrantCommand("ADMISSIONS_APPLICATION_REVIEW", "institution"),
        new CapabilityGrantCommand("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND", "faculty"));
  }

  private UUID publishRole(AuthorizationRoleBundleSummary role, UUID makerId, UUID checkerId) {
    UUID versionId = role.versions().getFirst().id();
    AuthorizationApprovalSummary approval = governanceService.submitRoleVersion(versionId, makerId);
    governanceService.decideApproval(approval.id(), checkerId, true, "Definition verified");
    return versionId;
  }

  private AuthorizationAssignmentSummary requestFloatingAssignment(
      AuthorizationRoleBundleSummary role, UUID principalId, UUID makerId) {
    return governanceService.requestAssignment(
        new CreateAssignmentCommand(
            AuthorizationPrincipalType.USER,
            principalId.toString(),
            role.id(),
            null,
            AuthorizationVersionPolicy.FLOATING,
            Map.of("institution", "INSTITUTION", "faculty", UUID.randomUUID().toString()),
            null,
            null),
        makerId);
  }

  private AuthorizationApprovalSummary pendingApproval(String targetType, UUID targetId) {
    return governanceService.listPendingApprovals().stream()
        .filter(request -> targetType.equals(request.targetType()))
        .filter(request -> targetId.equals(request.targetId()))
        .findFirst()
        .orElseThrow();
  }

  private CapabilityDefinition capabilityDefinition(String code) {
    return new CapabilityDefinition(
        code,
        code.replace('_', ' '),
        "Integration-test semantic capability",
        AuthorizationRiskLevel.ELEVATED,
        Set.of(AuthorizationScopeType.INSTITUTION));
  }

  @Test
  void pendingTasksRespectDecisionPermissionSelfApprovalAndDecisions() throws Exception {
    var maker = UUID.randomUUID();
    var checker = UUID.randomUUID();
    var user = UUID.randomUUID();
    var assignment = activeOfficer(user);
    governanceService.requestUserChanges(
        user, new UserAssignmentChanges(List.of(), List.of(), List.of(assignment)), maker);
    entities.flush();
    var pending = pendingApproval("REVOCATION", assignment);
    assertThat(register.approvals(Map.of()).items()).isNotEmpty();
    assertThat(register.approvals(Map.of("id", UUID.randomUUID().toString())).items()).isEmpty();
    var mvc =
        org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(webContext)
            .build();
    var previous = org.springframework.security.core.context.SecurityContextHolder.getContext();
    try {
      for (var role : List.of("unrelated", "maker", "checker", "system-admin", "completed")) {
        boolean own = role.equals("maker") || role.equals("system-admin");
        if (role.equals("completed")) {
          governanceService.decideApproval(pending.id(), checker, true, "Approved");
          entities.flush();
        }
        var jwt =
            org.springframework.security.oauth2.jwt.Jwt.withTokenValue("fixture")
                .header("alg", "test")
                .subject((own ? maker : checker).toString())
                .claim("realm_access", Map.of("roles", List.of(role)))
                .build();
        var auth =
            new org.springframework.security.oauth2.server.resource.authentication
                .JwtAuthenticationToken(
                jwt,
                List.of(
                    new org.springframework.security.core.authority.SimpleGrantedAuthority(
                        role.equals("unrelated")
                            ? "PERM_CORE_USER_MANAGE"
                            : "PERM_CORE_AUTHORIZATION_APPROVE")));
        var context =
            org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        org.springframework.security.core.context.SecurityContextHolder.setContext(context);
        var body =
            mvc.perform(
                    get("/api/core/approval-tasks").principal(auth).param("search", "Remove role"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        if (role.equals("checker") || role.equals("system-admin")) {
          assertThat(body)
              .contains(pending.id().toString(), "tab=approvals", "Remove role")
              .doesNotContain("originalVersions");
          assertThat(register.approvals(Map.of("id", pending.id().toString())).items()).hasSize(1);
        } else assertThat(body).doesNotContain(pending.id().toString());
      }
    } finally {
      org.springframework.security.core.context.SecurityContextHolder.setContext(previous);
    }
  }
}
