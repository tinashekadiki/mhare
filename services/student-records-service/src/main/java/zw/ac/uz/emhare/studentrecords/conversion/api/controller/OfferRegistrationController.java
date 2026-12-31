package zw.ac.uz.emhare.studentrecords.conversion.api.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.admissions.OfferRegistration;
import zw.ac.uz.emhare.common.security.permission.PublicEndpoint;
import zw.ac.uz.emhare.studentrecords.conversion.StudentNumberReservations;

/**
 * @author Tinashe K
 */
@RestController
public class OfferRegistrationController {
  private final StudentNumberReservations reservations;

  public OfferRegistrationController(StudentNumberReservations reservations) {
    this.reservations = reservations;
  }

  @PublicEndpoint("Restricted to the Admissions service account at publication.")
  @PreAuthorize(
      "isAuthenticated() and principal.claims['azp'] == @environment.getProperty('emhare.student-records.admissions-service-client-id')"
          + " and principal.claims['preferred_username'] == 'service-account-' + principal.claims['azp']")
  @PostMapping(OfferRegistration.PATH)
  public OfferRegistration.Result reserve(@RequestBody OfferRegistration.Request request) {
    return reservations.reserve(request);
  }
}
