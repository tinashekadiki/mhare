package zw.ac.uz.emhare.admissions.integration.http;

import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;

/** Service identity and one boolean per application. @author Tinashe K */
public interface RegistryOwnershipHttpService {
  @GetExchange(
      "/api/student-records/reporting/admissions-registration-outcomes/{applicationId}/registry-ownership")
  Boolean governsApplication(@PathVariable("applicationId") UUID applicationId);
}
