package zw.ac.uz.emhare.admissions.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.ClientCredentialsOAuth2AuthorizedClientProvider;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.endpoint.RestClientClientCredentialsTokenResponseClient;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientHttpServiceGroupConfigurer;
import org.springframework.web.service.registry.HttpServiceGroupConfigurer;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;

/**
 * Authenticates background Academic Setup calls without requiring a servlet request. @author
 * Tinashe K
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "emhare.admissions.academic-client.enabled", havingValue = "true")
public class AdmissionsBackgroundAuthenticationConfiguration {
  @Bean
  OAuth2AuthorizedClientManager admissionsBackgroundAuthorizedClientManager(
      ClientRegistrationRepository registrations, OAuth2AuthorizedClientService authorizedClients) {
    return createManager(registrations, authorizedClients, RestClient.create());
  }

  @Bean
  RestClientHttpServiceGroupConfigurer admissionsAcademicServiceAuthentication(
      @Qualifier("admissionsBackgroundAuthorizedClientManager") OAuth2AuthorizedClientManager manager) {
    return new RestClientHttpServiceGroupConfigurer() {
      @Override
      public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
      }

      @Override
      public void configureGroups(HttpServiceGroupConfigurer.Groups<RestClient.Builder> groups) {
        groups
            .filterByName("academic-setup")
            .forEachClient(
                (group, builder) ->
                    builder.requestInterceptor(
                        (request, body, execution) -> {
                          if (request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION) == null) {
                            var client =
                                manager.authorize(
                                    OAuth2AuthorizeRequest.withClientRegistrationId(
                                            "admissions-academic")
                                        .principal("admissions-worker")
                                        .build());
                            if (client == null || client.getAccessToken() == null) {
                              throw new ServiceDependencyUnavailableException(
                                  "Admissions could not authenticate its background Academic Setup request.",
                                  null);
                            }
                            request
                                .getHeaders()
                                .setBearerAuth(client.getAccessToken().getTokenValue());
                          }
                          return execution.execute(request, body);
                        }));
      }
    };
  }

  static OAuth2AuthorizedClientManager createManager(
      ClientRegistrationRepository registrations,
      OAuth2AuthorizedClientService authorizedClients,
      RestClient tokenClient) {
    var tokenResponseClient = new RestClientClientCredentialsTokenResponseClient();
    tokenResponseClient.setRestClient(
        tokenClient
            .mutate()
            .messageConverters(
                converters ->
                    converters.add(0, new OAuth2AccessTokenResponseHttpMessageConverter()))
            .defaultStatusHandler(new OAuth2ErrorResponseErrorHandler())
            .build());
    var provider = new ClientCredentialsOAuth2AuthorizedClientProvider();
    provider.setAccessTokenResponseClient(tokenResponseClient);
    var manager =
        new AuthorizedClientServiceOAuth2AuthorizedClientManager(registrations, authorizedClients);
    manager.setAuthorizedClientProvider(provider);
    return manager;
  }
}
