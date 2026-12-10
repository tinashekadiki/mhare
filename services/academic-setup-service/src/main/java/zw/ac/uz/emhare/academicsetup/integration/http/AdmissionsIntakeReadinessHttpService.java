package zw.ac.uz.emhare.academicsetup.integration.http;

import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.service.annotation.PostExchange;
import zw.ac.uz.emhare.common.admissions.IntakeOpeningRequest;

/**
 * Forwards the authenticated caller explicitly across the circuit breaker thread boundary. @author
 * Tinashe K
 */
public interface AdmissionsIntakeReadinessHttpService {
  @PostExchange("/api/admissions/intakes/opening-readiness")
  List<String> check(
      @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
      @RequestBody IntakeOpeningRequest request);
}
