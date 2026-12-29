package zw.ac.uz.emhare.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@org.springframework.context.annotation.Import(zw.ac.uz.emhare.common.web.CorrelationIdFilter.class)
@SpringBootApplication
@EnableConfigurationProperties(GatewayServiceTopologyProperties.class)
public class ApiGatewayApplication {

  public static void main(String[] args) {
    SpringApplication.run(ApiGatewayApplication.class, args);
  }
}
