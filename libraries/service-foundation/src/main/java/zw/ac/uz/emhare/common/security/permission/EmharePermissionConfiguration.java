package zw.ac.uz.emhare.common.security.permission;

import java.net.URI;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingClass;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.core.annotation.AnnotationTemplateExpressionDefaults;
import org.springframework.web.client.RestClient;

/**
 * Wires permission enforcement: {@code {value}} placeholders in {@link RequiresPermission}, and the
 * Core Identity permission source. Core Identity replaces the source with a local one.
 *
 * @author Tinashe K
 */
@Configuration
public class EmharePermissionConfiguration {

  static final String CORE_SERVICE_ID = "core-identity-service";

  /** Lets {@code @PreAuthorize("hasAuthority('PERM_{value}')")} read the annotation's value. */
  @Bean
  static AnnotationTemplateExpressionDefaults emhareAnnotationTemplateDefaults() {
    return new AnnotationTemplateExpressionDefaults();
  }

  @Bean
  EffectivePermissionSource coreIdentityPermissionSource(
      @Qualifier("emhareCoreIdentityLocation") Supplier<URI> coreIdentity) {
    return new CoreIdentityPermissionSource(
        coreIdentity,
        RestClient.builder()
            .requestInterceptor(
                zw.ac.uz.emhare.common.web.EmhareHttpServiceClientConfiguration.observe(
                    CORE_SERVICE_ID))
            .build());
  }

  /** Finds Core Identity through service discovery when the service uses it. */
  @Configuration
  @ConditionalOnClass(name = "org.springframework.cloud.client.loadbalancer.LoadBalancerClient")
  static class DiscoveredCoreIdentity {
    @Bean("emhareCoreIdentityLocation")
    Supplier<URI> emhareCoreIdentityLocation(
        ObjectProvider<LoadBalancerClient> loadBalancer, Environment environment) {
      URI fallback = configuredLocation(environment);
      return () -> {
        LoadBalancerClient client = loadBalancer.getIfAvailable();
        ServiceInstance instance = client == null ? null : client.choose(CORE_SERVICE_ID);
        return instance == null ? fallback : instance.getUri();
      };
    }
  }

  /** Uses the configured Core Identity URL when service discovery is not on the classpath. */
  @Configuration
  @ConditionalOnMissingClass("org.springframework.cloud.client.loadbalancer.LoadBalancerClient")
  static class ConfiguredCoreIdentity {
    @Bean("emhareCoreIdentityLocation")
    Supplier<URI> emhareCoreIdentityLocation(Environment environment) {
      URI location = configuredLocation(environment);
      return () -> location;
    }
  }

  static URI configuredLocation(Environment environment) {
    return URI.create(
        environment.getProperty("emhare.permissions.core-base-url", "http://localhost:8081"));
  }
}
