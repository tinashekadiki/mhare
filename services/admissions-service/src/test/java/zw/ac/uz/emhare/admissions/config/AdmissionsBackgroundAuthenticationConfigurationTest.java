package zw.ac.uz.emhare.admissions.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.InMemoryOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * Proves Rabbit workers obtain tokens without a servlet request or user session. @author Tinashe K
 */
class AdmissionsBackgroundAuthenticationConfigurationTest {
  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
  @SuppressWarnings("unchecked")
  void academicHttpClientUsesServiceAuthenticationOnlyWhenNoUserTokenExists(boolean userRequest) {
    var manager =
        org.mockito.Mockito.mock(
            org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager.class);
    var builder = RestClient.builder();
    var groups =
        org.mockito.Mockito.mock(
            org.springframework.web.service.registry.HttpServiceGroupConfigurer.Groups.class);
    org.mockito.Mockito.when(groups.filterByName("academic-setup")).thenReturn(groups);
    org.mockito.Mockito.doAnswer(
            invocation -> {
              org.springframework.web.service.registry.HttpServiceGroupConfigurer.ClientCallback<
                      RestClient.Builder>
                  callback = invocation.getArgument(0);
              callback.withClient(
                  org.mockito.Mockito.mock(
                      org.springframework.web.service.registry.HttpServiceGroup.class),
                  builder);
              return null;
            })
        .when(groups)
        .forEachClient(
            org.mockito.ArgumentMatchers.any(
                org.springframework.web.service.registry.HttpServiceGroupConfigurer.ClientCallback
                    .class));
    if (!userRequest) {
      var client =
          org.mockito.Mockito.mock(
              org.springframework.security.oauth2.client.OAuth2AuthorizedClient.class);
      org.mockito.Mockito.when(client.getAccessToken())
          .thenReturn(
              new org.springframework.security.oauth2.core.OAuth2AccessToken(
                  org.springframework.security.oauth2.core.OAuth2AccessToken.TokenType.BEARER,
                  "worker-token",
                  java.time.Instant.now(),
                  java.time.Instant.now().plusSeconds(300)));
      org.mockito.Mockito.when(manager.authorize(org.mockito.ArgumentMatchers.any()))
          .thenReturn(client);
    }
    var configurer =
        new AdmissionsBackgroundAuthenticationConfiguration()
            .admissionsAcademicServiceAuthentication(manager);
    assertThat(configurer.getOrder()).isEqualTo(org.springframework.core.Ordered.LOWEST_PRECEDENCE);
    configurer.configureGroups(groups);
    var server = MockRestServiceServer.bindTo(builder).build();
    server
        .expect(requestTo("https://academic.test/hierarchy"))
        .andExpect(
            org.springframework.test.web.client.match.MockRestRequestMatchers.header(
                "Authorization", "Bearer " + (userRequest ? "user-token" : "worker-token")))
        .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
    var request = builder.build().get().uri("https://academic.test/hierarchy");
    if (userRequest) request.header("Authorization", "Bearer user-token");
    request.retrieve().toBodilessEntity();
    server.verify();
    if (userRequest) org.mockito.Mockito.verifyNoInteractions(manager);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
  @SuppressWarnings("unchecked")
  void missingServiceTokenFailsClosedBeforeSendingTheRequest(boolean missingClient) {
    var manager =
        org.mockito.Mockito.mock(
            org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager.class);
    if (!missingClient) {
      org.mockito.Mockito.when(manager.authorize(org.mockito.ArgumentMatchers.any()))
          .thenReturn(
              org.mockito.Mockito.mock(
                  org.springframework.security.oauth2.client.OAuth2AuthorizedClient.class));
    }
    var builder = RestClient.builder();
    var groups =
        org.mockito.Mockito.mock(
            org.springframework.web.service.registry.HttpServiceGroupConfigurer.Groups.class);
    org.mockito.Mockito.when(groups.filterByName("academic-setup")).thenReturn(groups);
    org.mockito.Mockito.doAnswer(
            invocation -> {
              org.springframework.web.service.registry.HttpServiceGroupConfigurer.ClientCallback<
                      RestClient.Builder>
                  callback = invocation.getArgument(0);
              callback.withClient(
                  org.mockito.Mockito.mock(
                      org.springframework.web.service.registry.HttpServiceGroup.class),
                  builder);
              return null;
            })
        .when(groups)
        .forEachClient(
            org.mockito.ArgumentMatchers.any(
                org.springframework.web.service.registry.HttpServiceGroupConfigurer.ClientCallback
                    .class));
    new AdmissionsBackgroundAuthenticationConfiguration()
        .admissionsAcademicServiceAuthentication(manager)
        .configureGroups(groups);
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () ->
                builder
                    .build()
                    .get()
                    .uri("https://academic.test/hierarchy")
                    .retrieve()
                    .toBodilessEntity())
        .isInstanceOf(zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException.class);
  }

  @Test
  void backgroundWorkerObtainsAndReusesClientCredentialsWithoutUserAuthentication() {
    var registration =
        ClientRegistration.withRegistrationId("admissions-academic")
            .clientId("emhare-admissions-academic")
            .clientSecret("test-secret")
            .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
            .tokenUri("https://identity.test/token")
            .build();
    var registrations = new InMemoryClientRegistrationRepository(registration);
    var authorizedClients = new InMemoryOAuth2AuthorizedClientService(registrations);
    assertThat(
            new AdmissionsBackgroundAuthenticationConfiguration()
                .admissionsBackgroundAuthorizedClientManager(registrations, authorizedClients))
        .isInstanceOf(
            org.springframework.security.oauth2.client
                .AuthorizedClientServiceOAuth2AuthorizedClientManager.class);
    var tokenClient = RestClient.builder();
    var server = MockRestServiceServer.bindTo(tokenClient).build();
    server
        .expect(requestTo("https://identity.test/token"))
        .andRespond(
            withSuccess(
                "{\"access_token\":\"worker-token\",\"token_type\":\"Bearer\",\"expires_in\":300}",
                MediaType.APPLICATION_JSON));
    var manager =
        AdmissionsBackgroundAuthenticationConfiguration.createManager(
            registrations, authorizedClients, tokenClient.build());
    var request =
        OAuth2AuthorizeRequest.withClientRegistrationId("admissions-academic")
            .principal("admissions-worker")
            .build();
    assertThat(manager.authorize(request).getAccessToken().getTokenValue())
        .isEqualTo("worker-token");
    assertThat(manager.authorize(request).getAccessToken().getTokenValue())
        .isEqualTo("worker-token");
    server.verify();
  }
}
