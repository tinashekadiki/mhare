package zw.ac.uz.emhare.gateway;

import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthenticatedAuthorizationManager;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

/**
 * Defines public ingress exceptions and bearer-token protection for gateway APIs. @author Tinashe K
 */
@Configuration
public class GatewaySecurityConfiguration {

  @Bean
  @Order(1)
  SecurityFilterChain applicationPaymentReturnSecurityFilterChain(HttpSecurity http)
      throws Exception {
    http.securityMatcher("/api/finance/application-payment-returns/**")
        .csrf(AbstractHttpConfigurer::disable)
        .headers(headers -> headers.frameOptions(frameOptions -> frameOptions.disable()))
        .authorizeHttpRequests(authorize -> authorize.anyRequest().permitAll());
    return http.build();
  }

  @Bean
  @Order(2)
  SecurityFilterChain gatewaySecurityFilterChain(HttpSecurity http) throws Exception {
    http.csrf(AbstractHttpConfigurer::disable)
        .cors(Customizer.withDefaults())
        .authorizeHttpRequests(
            authorize ->
                authorize
                    .requestMatchers("/actuator/health/**", "/actuator/info")
                    .permitAll()
                    .requestMatchers("/api/admissions/referee-references/**")
                    .permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/communications/public/**")
                    .permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/release")
                    .permitAll()
                    .requestMatchers(HttpMethod.POST, "/api/notifications/provider-callbacks/**")
                    .permitAll()
                    .requestMatchers(HttpMethod.OPTIONS, "/**")
                    .permitAll()
                    .anyRequest()
                    .access(
                        AuthorizationManagers.allOf(
                            AuthenticatedAuthorizationManager.authenticated(),
                            (authentication, context) ->
                                new AuthorizationDecision(
                                    RolloutMonitorAccess.allowed(
                                        authentication.get(),
                                        context.getRequest().getMethod(),
                                        context.getRequest().getRequestURI())))))
        .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()));
    return http.build();
  }

  @Bean
  CorsConfigurationSource gatewayCorsConfigurationSource(
      @Value(
              "${emhare.gateway.cors.allowed-origins:http://localhost:3000,http://localhost:3001,http://localhost:3002,http://localhost:3100,http://localhost:3101,http://localhost:3102}")
          List<String> allowedOrigins) {
    CorsConfiguration configuration = new CorsConfiguration();
    configuration.setAllowedOrigins(allowedOrigins);
    configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
    configuration.setAllowedHeaders(
        List.of(
            "Authorization",
            "Content-Type",
            "X-Requested-With",
            "X-Correlation-ID",
            "X-Emhare-Webhook-Timestamp",
            "X-Emhare-Webhook-Signature"));
    configuration.setExposedHeaders(List.of("Location", "X-Correlation-ID"));
    configuration.setAllowCredentials(true);
    UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/**", configuration);
    return source;
  }

  @Bean
  FilterRegistrationBean<CorsFilter> gatewayCorsFilter(
      @Qualifier("gatewayCorsConfigurationSource") CorsConfigurationSource gatewayCorsConfigurationSource) {
    FilterRegistrationBean<CorsFilter> registrationBean =
        new FilterRegistrationBean<>(new CorsFilter(gatewayCorsConfigurationSource));
    registrationBean.setOrder(Ordered.HIGHEST_PRECEDENCE);
    return registrationBean;
  }
}
