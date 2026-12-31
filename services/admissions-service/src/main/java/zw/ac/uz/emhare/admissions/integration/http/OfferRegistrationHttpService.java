package zw.ac.uz.emhare.admissions.integration.http;

import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.PostExchange;
import zw.ac.uz.emhare.common.admissions.OfferRegistration;

/**
 * @author Tinashe K
 */
public interface OfferRegistrationHttpService {
  @PostExchange(OfferRegistration.PATH)
  OfferRegistration.Result reserve(@RequestBody OfferRegistration.Request request);
}
