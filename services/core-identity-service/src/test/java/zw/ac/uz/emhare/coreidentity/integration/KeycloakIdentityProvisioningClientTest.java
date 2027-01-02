package zw.ac.uz.emhare.coreidentity.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.URI;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import zw.ac.uz.emhare.coreidentity.rbac.IdentityProvisioningPort;

/**
 * @author Tinashe K
 */
class KeycloakIdentityProvisioningClientTest {

  private MockRestServiceServer mockKeycloak;
  private KeycloakIdentityProvisioningClient provisioningClient;

  @BeforeEach
  void setUp() {
    RestClient.Builder restClientBuilder = RestClient.builder();
    mockKeycloak = MockRestServiceServer.bindTo(restClientBuilder).build();
    provisioningClient =
        new KeycloakIdentityProvisioningClient(
            restClientBuilder,
            "https://keycloak.example.test",
            "emhare",
            "emhare-core-identity-provisioner",
            "test-client-secret");
  }

  @Test
  void provisionUser_shouldCreateKeycloakUserWithTemporaryPassword() {
    UUID keycloakUserId = UUID.randomUUID();
    expectAccessToken();
    expectEmptyUserLookup("username", "finance.operator");
    expectEmptyUserLookup("email", "finance.operator@example.test");
    mockKeycloak
        .expect(requestTo("https://keycloak.example.test/admin/realms/emhare/users"))
        .andExpect(method(POST))
        .andExpect(jsonPath("$.username").value("finance.operator@example.test"))
        .andExpect(jsonPath("$.email").value("finance.operator@example.test"))
        .andExpect(jsonPath("$.emailVerified").value(true))
        .andExpect(jsonPath("$.requiredActions[0]").value("UPDATE_PASSWORD"))
        .andExpect(jsonPath("$.credentials[0].temporary").value(true))
        .andRespond(
            request ->
                withStatus(HttpStatus.CREATED)
                    .location(
                        URI.create(
                            "https://keycloak.example.test/admin/realms/emhare/users/"
                                + keycloakUserId))
                    .createResponse(request));

    IdentityProvisioningPort.ProvisionedIdentity result =
        provisioningClient.provisionUser(
            "finance.operator", "finance.operator@example.test", "Finance Operator");

    assertEquals(keycloakUserId, result.keycloakUserId());
    assertTrue(result.created());
    assertNotNull(result.temporaryPassword());
    assertTrue(result.temporaryPassword().length() >= 20);
    mockKeycloak.verify();
  }

  @Test
  void provisionUser_shouldReuseMatchingKeycloakUser() {
    UUID keycloakUserId = UUID.randomUUID();
    String keycloakUser =
        """
[{"id":"%s","username":"finance.operator@example.test","email":"finance.operator@example.test"}]
"""
            .formatted(keycloakUserId);
    expectAccessToken();
    expectEmptyUserLookup("username", "finance.operator");
    expectUserLookup("email", "finance.operator@example.test", keycloakUser);

    IdentityProvisioningPort.ProvisionedIdentity result =
        provisioningClient.provisionUser(
            "finance.operator", "finance.operator@example.test", "Finance Operator");

    assertEquals(keycloakUserId, result.keycloakUserId());
    assertFalse(result.created());
    assertEquals(null, result.temporaryPassword());
    mockKeycloak.verify();
  }

  @Test
  void deleteUser_shouldRemoveKeycloakIdentity() {
    UUID keycloakUserId = UUID.randomUUID();
    expectAccessToken();
    mockKeycloak
        .expect(
            requestTo("https://keycloak.example.test/admin/realms/emhare/users/" + keycloakUserId))
        .andExpect(method(DELETE))
        .andRespond(withNoContent());

    provisioningClient.deleteUser(keycloakUserId);

    mockKeycloak.verify();
  }

  @Test
  void updateOfficialName_shouldSynchronizeApprovedNamesToKeycloak() {
    UUID keycloakUserId = UUID.randomUUID();
    expectAccessToken();
    mockKeycloak
        .expect(
            requestTo("https://keycloak.example.test/admin/realms/emhare/users/" + keycloakUserId))
        .andExpect(method(PUT))
        .andExpect(jsonPath("$.firstName").value("Tinashe Kudzai"))
        .andExpect(jsonPath("$.lastName").value("Kadiki"))
        .andRespond(withNoContent());

    provisioningClient.updateOfficialName(keycloakUserId, "Tinashe", "Kudzai", "Kadiki");

    mockKeycloak.verify();
  }

  @Test
  void reusesUnexpiredServiceAccountTokenAcrossOperations() {
    UUID id = UUID.randomUUID();
    mockKeycloak
        .expect(method(POST))
        .andRespond(
            withSuccess(
                "{\"access_token\":\"temporary\",\"expires_in\":300}", MediaType.APPLICATION_JSON));
    for (int i = 0; i < 2; i++) {
      mockKeycloak
          .expect(method(DELETE))
          .andExpect(
              org.springframework.test.web.client.match.MockRestRequestMatchers.header(
                  "Authorization", "Bearer temporary"))
          .andRespond(withNoContent());
    }
    provisioningClient.deleteUser(id);
    provisioningClient.deleteUser(id);
    mockKeycloak.verify();
  }

  @Test
  void invalidatesRejectedTokensWithoutReplayingWrites() {
    UUID id = UUID.randomUUID();
    mockKeycloak
        .expect(method(POST))
        .andRespond(
            withSuccess(
                "{\"access_token\":\"temporary\",\"expires_in\":300}", MediaType.APPLICATION_JSON));
    mockKeycloak.expect(method(DELETE)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
    expectAccessToken();
    mockKeycloak.expect(method(DELETE)).andRespond(withNoContent());
    org.junit.jupiter.api.Assertions.assertThrows(
        zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException.class,
        () -> provisioningClient.deleteUser(id));
    provisioningClient.deleteUser(id);
    mockKeycloak.verify();
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(
      strings = {"updated", "already set", "ignored", "conflict", "wrong subject", "empty"})
  void onlyChangesTheLinkedUsernameAndVerifiesKeycloakSavedIt(String situation) {
    UUID id = UUID.randomUUID();
    String url = "https://keycloak.example.test/admin/realms/emhare/users/" + id;
    String account = "{\"id\":\"" + id + "\",\"username\":\"r270001a\",\"enabled\":true}";
    String original = account.replace("r270001a", "applicant@example.test");
    expectAccessToken();
    var initial = mockKeycloak.expect(requestTo(url)).andExpect(method(GET));
    switch (situation) {
      case "empty" -> initial.andRespond(withNoContent());
      case "wrong subject" ->
          initial.andRespond(
              withSuccess(
                  account.replace(id.toString(), UUID.randomUUID().toString()),
                  MediaType.APPLICATION_JSON));
      case "already set" -> initial.andRespond(withSuccess(account, MediaType.APPLICATION_JSON));
      default -> {
        initial.andRespond(withSuccess(original, MediaType.APPLICATION_JSON));
        var update =
            mockKeycloak
                .expect(requestTo(url))
                .andExpect(method(PUT))
                .andExpect(
                    org.springframework.test.web.client.match.MockRestRequestMatchers.content()
                        .string("{\"username\":\"R270001A\"}"));
        if ("conflict".equals(situation)) update.andRespond(withStatus(HttpStatus.CONFLICT));
        else {
          update.andRespond(withNoContent());
          mockKeycloak
              .expect(requestTo(url))
              .andExpect(method(GET))
              .andRespond(
                  withSuccess(
                      "ignored".equals(situation) ? original : account,
                      MediaType.APPLICATION_JSON));
        }
      }
    }
    if (situation.equals("updated") || situation.equals("already set")) {
      provisioningClient.synchronizeStudentUsername(id, "R270001A");
    } else {
      org.junit.jupiter.api.Assertions.assertThrows(
          RuntimeException.class,
          () -> provisioningClient.synchronizeStudentUsername(id, "R270001A"));
    }
    mockKeycloak.verify();
  }

  private void expectAccessToken() {
    mockKeycloak
        .expect(
            requestTo("https://keycloak.example.test/realms/emhare/protocol/openid-connect/token"))
        .andExpect(method(POST))
        .andRespond(
            withSuccess("{\"access_token\":\"provisioning-token\"}", MediaType.APPLICATION_JSON));
  }

  private void expectEmptyUserLookup(String field, String encodedValue) {
    expectUserLookup(field, encodedValue, "[]");
  }

  private void expectUserLookup(String field, String encodedValue, String responseBody) {
    mockKeycloak
        .expect(
            requestTo(
                "https://keycloak.example.test/admin/realms/emhare/users?"
                    + field
                    + "="
                    + encodedValue
                    + "&exact=true"))
        .andExpect(method(GET))
        .andRespond(withSuccess(responseBody, MediaType.APPLICATION_JSON));
  }

  @Test
  void requestsOnlyWebLoginErrorsAndIgnoresSensitiveDetails() {
    expectAccessToken();
    mockKeycloak
        .expect(
            requestTo(
                "https://keycloak.example.test/admin/realms/emhare/events?type=LOGIN_ERROR&client=emhare-web&dateFrom=1000&dateTo=2000&direction=asc&first=100&max=100"))
        .andExpect(method(GET))
        .andRespond(
            withSuccess(
                """
[{"id":"event-1","time":1234,"type":"LOGIN_ERROR","clientId":"emhare-web","userId":"12345678-1234-1234-1234-123456789012","ipAddress":"192.0.2.35","error":"invalid_user_credentials","sessionId":"private","details":{"username":"private"}}]
""",
                MediaType.APPLICATION_JSON));
    var event = provisioningClient.loginErrors("emhare-web", 1000, 2000, 100, 100).getFirst();
    assertEquals("event-1", event.id());
    assertEquals(1234L, event.time());
    assertEquals("192.0.2.35", event.ipAddress());
    assertFalse(event.toString().contains("private"));
    mockKeycloak.verify();
  }
}
