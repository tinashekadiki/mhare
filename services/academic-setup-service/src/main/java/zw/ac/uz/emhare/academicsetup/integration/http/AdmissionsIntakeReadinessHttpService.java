package zw.ac.uz.emhare.academicsetup.integration.http;

import java.util.List;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.PostExchange;
import zw.ac.uz.emhare.common.admissions.IntakeOpeningRequest;

/**
 * The caller's permissions and correlation ID follow the ordinary internal client. @author Tinashe
 * K
 */
public interface AdmissionsIntakeReadinessHttpService {
  @PostExchange("/api/admissions/intakes/opening-readiness")
  List<String> check(@RequestBody IntakeOpeningRequest request);
}
