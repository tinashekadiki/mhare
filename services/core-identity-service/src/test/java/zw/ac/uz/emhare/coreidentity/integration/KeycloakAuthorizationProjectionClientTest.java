package zw.ac.uz.emhare.coreidentity.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.RestClient;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType;

/** Keycloak authorization projection contract tests. @author Tinashe K */
class KeycloakAuthorizationProjectionClientTest {

  private MockRestServiceServer keycloak;
  private KeycloakAuthorizationProjectionClient client;

  @BeforeEach
  void setUp() {
    RestClient.Builder builder = RestClient.builder();
    keycloak = MockRestServiceServer.bindTo(builder).build();
    client =
        new KeycloakAuthorizationProjectionClient(
            builder,
            "http://keycloak.test",
            "emhare",
            "core-provisioner",
            "secret",
            "emhare-authorization");
  }

  @Test
  void readsFullMembershipPathsForTheSelectedUser() {
    expectToken();
    var subject = UUID.randomUUID();
    keycloak
        .expect(
            requestTo(
                "http://keycloak.test/admin/realms/emhare/users/"
                    + subject
                    + "/groups?first=0&max=100"))
        .andRespond(
            withSuccess(
                """
            [{"path":"/staff/admissions"},{"path":"/staff/finance"}]
            """,
                MediaType.APPLICATION_JSON));
    assertThat(client.userGroupPaths(subject))
        .containsExactlyInAnyOrder("/staff/admissions", "/staff/finance");
    keycloak.verify();
  }

  @Test
  void rejectsMissingAndNonAdvancingMembershipPages() {
    expectToken();
    var subject = UUID.randomUUID();
    var path = "http://keycloak.test/admin/realms/emhare/users/" + subject + "/groups?first=";
    var fullPage =
        "[" + String.join(",", java.util.Collections.nCopies(100, "{\"path\":\"/staff\"}")) + "]";
    keycloak.expect(requestTo(path + "0&max=100")).andRespond(withNoContent());
    expectToken();
    keycloak
        .expect(requestTo(path + "0&max=100"))
        .andRespond(withSuccess(fullPage, MediaType.APPLICATION_JSON));
    keycloak
        .expect(requestTo(path + "100&max=100"))
        .andRespond(withSuccess(fullPage, MediaType.APPLICATION_JSON));
    assertThatThrownBy(() -> client.userGroupPaths(subject)).hasMessageContaining("no data");
    assertThatThrownBy(() -> client.userGroupPaths(subject))
        .hasMessageContaining("did not advance");
    keycloak.verify();
  }

  @Test
  void constructsTheProductionClientWithoutAContainerManagedRestClientBuilder() {
    MockEnvironment environment =
        new MockEnvironment()
            .withProperty(
                "emhare.identity-provisioning.keycloak.server-url", "http://keycloak.test")
            .withProperty("emhare.identity-provisioning.keycloak.realm", "emhare")
            .withProperty("emhare.identity-provisioning.keycloak.client-id", "core-provisioner")
            .withProperty("emhare.identity-provisioning.keycloak.client-secret", "secret")
            .withProperty(
                "emhare.authorization.keycloak.projection-client-id", "emhare-authorization");

    KeycloakAuthorizationProjectionClient productionClient =
        new KeycloakAuthorizationProjectionClient(environment);

    assertThat(productionClient).isNotNull();
  }

  @Test
  void resolvesNestedGroupByItsFullKeycloakPathBeforeCheckingProjection() {
    expectToken();
    expectProjectionClient();
    keycloak
        .expect(
            once(),
            requestTo(
                "http://keycloak.test/admin/realms/emhare/group-by-path/faculties/engineering/admissions"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(
            withSuccess(
                "{\"id\":\"group-id\",\"name\":\"admissions\",\"path\":\"/faculties/engineering/admissions\"}",
                MediaType.APPLICATION_JSON));
    keycloak
        .expect(
            once(),
            requestTo(
                "http://keycloak.test/admin/realms/emhare/groups/group-id/role-mappings/clients/projection-client-id"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(
            withSuccess(
                "[{\"id\":\"role-id\",\"name\":\"emhare-role-faculty-admissions\"}]",
                MediaType.APPLICATION_JSON));

    boolean projected =
        client.hasClientRole(
            AuthorizationPrincipalType.GROUP,
            "/faculties/engineering/admissions",
            null,
            "FACULTY_ADMISSIONS");

    assertThat(projected).isTrue();
    keycloak.verify();
  }

  @Test
  void createsOrUpdatesTheDedicatedProjectionClientRole() {
    expectToken();
    expectProjectionClient();
    expectRoleLookup(HttpStatus.NOT_FOUND);
    keycloak
        .expect(
            once(),
            requestTo(
                "http://keycloak.test/admin/realms/emhare/clients/projection-client-id/roles"))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withNoContent());

    client.upsertClientRole("FACULTY_ADMISSIONS", "Faculty admissions", "Scoped reviewer");
    keycloak.verify();

    setUp();
    expectToken();
    expectProjectionClient();
    expectRoleLookup(HttpStatus.OK);
    keycloak
        .expect(
            once(),
            requestTo(
                "http://keycloak.test/admin/realms/emhare/clients/projection-client-id/roles/emhare-role-faculty-admissions"))
        .andExpect(method(HttpMethod.PUT))
        .andRespond(withNoContent());

    client.upsertClientRole("FACULTY_ADMISSIONS", "Faculty admissions", "Updated reviewer");
    keycloak.verify();
  }

  @Test
  void assignsAndRemovesClientRolesForUsersAndNestedGroups() {
    UUID userId = UUID.randomUUID();
    expectToken();
    expectProjectionClient();
    expectRoleLookup(HttpStatus.OK);
    keycloak
        .expect(
            once(),
            requestTo(
                "http://keycloak.test/admin/realms/emhare/users/"
                    + userId
                    + "/role-mappings/clients/projection-client-id"))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withNoContent());

    client.assignClientRole(
        AuthorizationPrincipalType.USER, userId.toString(), userId, "FACULTY_ADMISSIONS");
    keycloak.verify();

    setUp();
    expectToken();
    expectProjectionClient();
    expectRoleLookup(HttpStatus.OK);
    expectNestedGroup();
    keycloak
        .expect(
            once(),
            requestTo(
                "http://keycloak.test/admin/realms/emhare/groups/group-id/role-mappings/clients/projection-client-id"))
        .andExpect(method(HttpMethod.DELETE))
        .andRespond(withNoContent());

    client.removeClientRole(
        AuthorizationPrincipalType.GROUP,
        "/faculties/engineering/admissions",
        null,
        "FACULTY_ADMISSIONS");
    keycloak.verify();
  }

  @Test
  void rejectsUnlinkedUsersInvalidGroupPathsAndMissingProjectionRecords() {
    expectToken();
    expectProjectionClient();
    assertThatThrownBy(
            () ->
                client.hasClientRole(
                    AuthorizationPrincipalType.USER, "user", null, "FACULTY_ADMISSIONS"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("not linked");

    setUp();
    expectToken();
    expectProjectionClient();
    assertThatThrownBy(
            () ->
                client.hasClientRole(
                    AuthorizationPrincipalType.GROUP,
                    "faculties/engineering",
                    null,
                    "FACULTY_ADMISSIONS"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("full group path");

    setUp();
    expectToken();
    expectProjectionClient();
    keycloak
        .expect(
            once(),
            requestTo("http://keycloak.test/admin/realms/emhare/group-by-path/faculties/missing"))
        .andRespond(withStatus(HttpStatus.NOT_FOUND));
    assertThatThrownBy(
            () ->
                client.hasClientRole(
                    AuthorizationPrincipalType.GROUP,
                    "/faculties/missing",
                    null,
                    "FACULTY_ADMISSIONS"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("not found");
  }

  @Test
  void translatesKeycloakTransportFailuresAndRejectsIncompleteConfiguration() {
    keycloak
        .expect(
            once(), requestTo("http://keycloak.test/realms/emhare/protocol/openid-connect/token"))
        .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
    assertThatThrownBy(
            () ->
                client.hasClientRole(
                    AuthorizationPrincipalType.USER, "user", UUID.randomUUID(), "ROLE"))
        .isInstanceOf(ServiceDependencyUnavailableException.class)
        .hasMessageContaining("authentication");

    RestClient.Builder builder = RestClient.builder();
    assertThatThrownBy(
            () ->
                new KeycloakAuthorizationProjectionClient(
                    builder, " ", "emhare", "client", "secret", "projection"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("server URL");
    assertThatThrownBy(
            () ->
                new KeycloakAuthorizationProjectionClient(
                    builder, "http://keycloak.test/", null, "client", "secret", "projection"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("realm");
  }

  @Test
  void failsClosedForEmptyTokensClientsRolesAndRoleRegisters() {
    keycloak
        .expect(
            once(), requestTo("http://keycloak.test/realms/emhare/protocol/openid-connect/token"))
        .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
    assertThatThrownBy(
            () ->
                client.hasClientRole(
                    AuthorizationPrincipalType.USER, "user", UUID.randomUUID(), "ROLE"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("no administration token");

    setUp();
    expectToken();
    keycloak
        .expect(
            once(),
            requestTo(
                "http://keycloak.test/admin/realms/emhare/clients?clientId=emhare-authorization"))
        .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
    assertThatThrownBy(
            () ->
                client.hasClientRole(
                    AuthorizationPrincipalType.USER, "user", UUID.randomUUID(), "ROLE"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("projection client not found");

    setUp();
    expectToken();
    expectProjectionClient();
    expectRoleLookup(HttpStatus.NOT_FOUND);
    assertThatThrownBy(
            () ->
                client.assignClientRole(
                    AuthorizationPrincipalType.USER,
                    "user",
                    UUID.randomUUID(),
                    "FACULTY_ADMISSIONS"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("client role does not exist");
  }

  @Test
  void returnsFalseForNullRoleRegistersAndRejectsMismatchedGroups() {
    UUID userId = UUID.randomUUID();
    expectToken();
    expectProjectionClient();
    keycloak
        .expect(
            once(),
            requestTo(
                "http://keycloak.test/admin/realms/emhare/users/"
                    + userId
                    + "/role-mappings/clients/projection-client-id"))
        .andRespond(withSuccess("null", MediaType.APPLICATION_JSON));
    assertThat(
            client.hasClientRole(
                AuthorizationPrincipalType.USER, "user", userId, "FACULTY_ADMISSIONS"))
        .isFalse();

    setUp();
    expectToken();
    expectProjectionClient();
    keycloak
        .expect(
            once(),
            requestTo("http://keycloak.test/admin/realms/emhare/group-by-path/faculties/wrong"))
        .andRespond(
            withSuccess(
                "{\"id\":\"group-id\",\"name\":\"wrong\",\"path\":\"/another/path\"}",
                MediaType.APPLICATION_JSON));
    assertThatThrownBy(
            () ->
                client.hasClientRole(
                    AuthorizationPrincipalType.GROUP,
                    "/faculties/wrong",
                    null,
                    "FACULTY_ADMISSIONS"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("group was not found");
  }

  @Test
  void translatesRoleUpdateMappingAndLookupTransportFailures() {
    expectToken();
    expectProjectionClient();
    expectRoleLookup(HttpStatus.OK);
    keycloak
        .expect(
            once(),
            requestTo(
                "http://keycloak.test/admin/realms/emhare/clients/projection-client-id/roles/emhare-role-faculty-admissions"))
        .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
    assertThatThrownBy(
            () ->
                client.upsertClientRole("FACULTY_ADMISSIONS", "Faculty admissions", "Description"))
        .isInstanceOf(ServiceDependencyUnavailableException.class)
        .hasMessageContaining("could not project role");

    setUp();
    UUID userId = UUID.randomUUID();
    expectToken();
    expectProjectionClient();
    expectRoleLookup(HttpStatus.OK);
    keycloak
        .expect(
            once(),
            requestTo(
                "http://keycloak.test/admin/realms/emhare/users/"
                    + userId
                    + "/role-mappings/clients/projection-client-id"))
        .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
    assertThatThrownBy(
            () ->
                client.assignClientRole(
                    AuthorizationPrincipalType.USER, "user", userId, "FACULTY_ADMISSIONS"))
        .isInstanceOf(ServiceDependencyUnavailableException.class)
        .hasMessageContaining("role mapping");

    setUp();
    expectToken();
    keycloak
        .expect(
            once(),
            requestTo(
                "http://keycloak.test/admin/realms/emhare/clients?clientId=emhare-authorization"))
        .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
    assertThatThrownBy(
            () ->
                client.hasClientRole(
                    AuthorizationPrincipalType.USER, "user", UUID.randomUUID(), "ROLE"))
        .isInstanceOf(ServiceDependencyUnavailableException.class)
        .hasMessageContaining("projection client lookup");
  }

  @Test
  void reconcilesOnlyPermissionClientCompositesAndRemovesRevokedAccess() {
    expectCompositeLookup("[{\"id\":\"obsolete\",\"name\":\"emhare-perm-old\"}]");
    keycloak
        .expect(
            requestTo(
                "http://keycloak.test/admin/realms/emhare/clients/projection-client-id/roles/emhare-role-reader/composites"))
        .andExpect(method(HttpMethod.DELETE))
        .andRespond(withNoContent());
    client.setRolePermissions("READER", java.util.Set.of());
    keycloak.verify();
  }

  @Test
  void addsOnlyNewPermissionsAndKeepsExistingComposites() {
    expectCompositeLookup(
        "[{\"id\":\"kept\",\"name\":\"emhare-perm-keep\"},{\"id\":\"other\",\"name\":\"unmanaged\"}]");
    keycloak
        .expect(
            requestTo(
                "http://keycloak.test/admin/realms/emhare/clients/permission-client-id/roles/emhare-perm-read"))
        .andRespond(
            withSuccess(
                "{\"id\":\"read\",\"name\":\"emhare-perm-read\"}", MediaType.APPLICATION_JSON));
    keycloak
        .expect(
            requestTo(
                "http://keycloak.test/admin/realms/emhare/clients/projection-client-id/roles/emhare-role-reader/composites"))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withNoContent());
    client.setRolePermissions("READER", java.util.Set.of("KEEP", "READ"));
    keycloak.verify();
  }

  @Test
  void retriesCompositeProjectionUntilThePermissionRoleExists() {
    expectCompositeLookup("[]");
    keycloak
        .expect(
            requestTo(
                "http://keycloak.test/admin/realms/emhare/clients/permission-client-id/roles/emhare-perm-read"))
        .andRespond(withStatus(HttpStatus.NOT_FOUND));
    assertThatThrownBy(() -> client.setRolePermissions("READER", java.util.Set.of("READ")))
        .isInstanceOf(ServiceDependencyUnavailableException.class)
        .hasMessageContaining("emhare-perm-read");
    keycloak.verify();
  }

  @Test
  void identifiesTheDeniedClientAndStatusWithoutIncludingCredentialsOrResponseBody() {
    expectToken();
    keycloak
        .expect(
            requestTo(
                "http://keycloak.test/admin/realms/emhare/clients?clientId=emhare-permissions"))
        .andRespond(withStatus(HttpStatus.FORBIDDEN).body("private upstream detail"));
    assertThatThrownBy(() -> client.upsertPermissionRole("READ", "Read", "Read records"))
        .hasMessageContaining("emhare-permissions")
        .hasMessageContaining("403")
        .hasMessageNotContaining("private upstream detail");
  }

  @Test
  void reportsTransportFailureWithTheTargetClient() {
    expectToken();
    keycloak
        .expect(
            requestTo(
                "http://keycloak.test/admin/realms/emhare/clients?clientId=emhare-permissions"))
        .andRespond(
            request -> {
              throw new java.io.IOException("connection failed");
            });
    assertThatThrownBy(() -> client.upsertPermissionRole("READ", "Read", "Read records"))
        .isInstanceOf(ServiceDependencyUnavailableException.class)
        .hasMessageContaining("emhare-permissions");
  }

  private void expectCompositeLookup(String response) {
    expectToken();
    expectProjectionClient();
    keycloak
        .expect(
            requestTo(
                "http://keycloak.test/admin/realms/emhare/clients?clientId=emhare-permissions"))
        .andRespond(
            withSuccess(
                "[{\"id\":\"permission-client-id\",\"clientId\":\"emhare-permissions\"}]",
                MediaType.APPLICATION_JSON));
    keycloak
        .expect(
            requestTo(
                "http://keycloak.test/admin/realms/emhare/clients/projection-client-id/roles/emhare-role-reader/composites/clients/permission-client-id"))
        .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));
  }

  private void expectToken() {
    keycloak
        .expect(
            once(), requestTo("http://keycloak.test/realms/emhare/protocol/openid-connect/token"))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withSuccess("{\"access_token\":\"admin-token\"}", MediaType.APPLICATION_JSON));
  }

  private void expectProjectionClient() {
    keycloak
        .expect(
            once(),
            requestTo(
                "http://keycloak.test/admin/realms/emhare/clients?clientId=emhare-authorization"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(
            withSuccess(
                "[{\"id\":\"projection-client-id\",\"clientId\":\"emhare-authorization\"}]",
                MediaType.APPLICATION_JSON));
  }

  private void expectRoleLookup(HttpStatus status) {
    ResponseActions expectation =
        keycloak
            .expect(
                once(),
                requestTo(
                    "http://keycloak.test/admin/realms/emhare/clients/projection-client-id/roles/emhare-role-faculty-admissions"))
            .andExpect(method(HttpMethod.GET));
    if (status == HttpStatus.OK) {
      expectation.andRespond(
          withSuccess(
              "{\"id\":\"role-id\",\"name\":\"emhare-role-faculty-admissions\",\"description\":\"Role\"}",
              MediaType.APPLICATION_JSON));
    } else {
      expectation.andRespond(withStatus(status));
    }
  }

  private void expectNestedGroup() {
    keycloak
        .expect(
            once(),
            requestTo(
                "http://keycloak.test/admin/realms/emhare/group-by-path/faculties/engineering/admissions"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(
            withSuccess(
                "{\"id\":\"group-id\",\"name\":\"admissions\",\"path\":\"/faculties/engineering/admissions\"}",
                MediaType.APPLICATION_JSON));
  }
}
