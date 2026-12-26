package zw.ac.uz.emhare.finance;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.service.registry.ImportHttpServices;
import zw.ac.uz.emhare.common.web.ApplicantCategoryLookup;
import zw.ac.uz.emhare.finance.integration.http.CoreIdentityHttpService;

@SpringBootApplication(scanBasePackages = "zw.ac.uz.emhare")
@ImportHttpServices(
    group = "core-identity",
    types = {CoreIdentityHttpService.class, ApplicantCategoryLookup.class})
public class FinanceServiceApplication {

  public static void main(String[] args) {
    SpringApplication.run(FinanceServiceApplication.class, args);
  }
}
