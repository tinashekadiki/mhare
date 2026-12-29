package zw.ac.uz.emhare.discovery;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.netflix.eureka.server.EnableEurekaServer;

/** Internal service registry for eMhare Compose and VM deployments. @author Tinashe K */
@EnableEurekaServer
@org.springframework.context.annotation.Import(zw.ac.uz.emhare.common.web.CorrelationIdFilter.class)
@SpringBootApplication
public class DiscoveryServerApplication {

  public static void main(String[] args) {
    SpringApplication.run(DiscoveryServerApplication.class, args);
  }
}
