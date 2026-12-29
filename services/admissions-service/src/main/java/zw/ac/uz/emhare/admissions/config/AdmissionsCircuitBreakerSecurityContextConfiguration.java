package zw.ac.uz.emhare.admissions.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JCircuitBreakerFactory;
import org.springframework.cloud.client.circuitbreaker.Customizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.concurrent.DelegatingSecurityContextExecutorService;
import zw.ac.uz.emhare.common.support.SupportEvents;

/**
 * Preserves the authenticated request identity across circuit-breaker worker threads. @author
 * Tinashe K
 */
@Configuration(proxyBeanMethods = false)
public class AdmissionsCircuitBreakerSecurityContextConfiguration {

  @Bean(name = "admissionsCircuitBreakerExecutor", destroyMethod = "shutdown")
  ExecutorService admissionsCircuitBreakerExecutor() {
    ExecutorService workerExecutor =
        new ThreadPoolExecutor(
            4,
            4,
            0L,
            TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<>(),
            Thread.ofPlatform().name("admissions-http-", 0).factory()) {
          @Override
          public void execute(Runnable command) {
            super.execute(SupportEvents.correlated(command));
          }
        };
    return new DelegatingSecurityContextExecutorService(workerExecutor);
  }

  @Bean
  Customizer<Resilience4JCircuitBreakerFactory> admissionsCircuitBreakerExecutorCustomizer(
      ExecutorService admissionsCircuitBreakerExecutor) {
    return factory -> factory.configureExecutorService(admissionsCircuitBreakerExecutor);
  }
}
