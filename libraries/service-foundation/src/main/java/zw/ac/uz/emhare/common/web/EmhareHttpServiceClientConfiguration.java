package zw.ac.uz.emhare.common.web;

import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.event.Level;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.client.support.RestClientHttpServiceGroupConfigurer;

/**
 * Propagates user and correlation context through internal HTTP Service Clients. @author Tinashe K
 */
@Configuration
public class EmhareHttpServiceClientConfiguration {

  @Bean
  RestClientHttpServiceGroupConfigurer emhareHttpServiceContextConfigurer() {
    return groups ->
        groups.forEachClient(
            (group, builder) ->
                builder.requestInterceptor(
                    (request, body, execution) -> {
                      Authentication authentication =
                          SecurityContextHolder.getContext().getAuthentication();
                      if (authentication instanceof JwtAuthenticationToken jwtAuthenticationToken) {
                        request
                            .getHeaders()
                            .setBearerAuth(jwtAuthenticationToken.getToken().getTokenValue());
                      }
                      request.getHeaders().set(HttpHeaders.ACCEPT, "application/json");
                      return observe(group.name()).intercept(request, body, execution);
                    }));
  }

  public static ClientHttpRequestInterceptor observe(String dependency) {
    return (request, body, execution) -> {
      String correlationId = MDC.get("correlationId");
      if (correlationId != null && !correlationId.isBlank()) {
        request.getHeaders().set(CorrelationIdFilter.CORRELATION_ID_HEADER, correlationId);
      }
      long start = System.nanoTime();
      int status = 0;
      try {
        var response = execution.execute(request, body);
        status = response.getStatusCode().value();
        return response;
      } finally {
        long elapsed = (System.nanoTime() - start) / 1000000;
        LoggerFactory.getLogger(EmhareHttpServiceClientConfiguration.class)
            .atLevel(status == 0 || status >= 400 ? Level.WARN : Level.INFO)
            .addKeyValue("event", "http.dependency")
            .addKeyValue("dependency", dependency)
            .addKeyValue("status", status)
            .addKeyValue("durationMs", elapsed)
            .log("{} call returned {} in {} ms", dependency, status, elapsed);
      }
    };
  }
}
