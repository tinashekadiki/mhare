package zw.ac.uz.emhare.admissions.application;

import org.springframework.stereotype.Service;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionOffer;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationPriorUzDeclaration;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationPriorUzDeclarationRepository;
import zw.ac.uz.emhare.admissions.integration.http.OfferRegistrationHttpService;
import zw.ac.uz.emhare.common.admissions.OfferRegistration;

/**
 * @author Tinashe K
 */
@Service
public class OfferRegistrationService {
  private final OfferRegistrationHttpService registry;
  private final ApplicationPriorUzDeclarationRepository previousStudy;

  public OfferRegistrationService(
      OfferRegistrationHttpService registry,
      ApplicationPriorUzDeclarationRepository previousStudy) {
    this.registry = registry;
    this.previousStudy = previousStudy;
  }

  void reserveRegistrationNumber(AdmissionOffer offer) {
    if (offer.getRegistrationNumber() != null) return;
    var application = offer.getApplication();
    var applicant = application.getApplicant();
    boolean declared =
        previousStudy
            .findByApplicationIdAndDeletedAtIsNull(application.getId())
            .map(ApplicationPriorUzDeclaration::isPreviouslyStudiedAtUz)
            .orElse(false);
    var result =
        registry.reserve(
            new OfferRegistration.Request(
                applicant.getUserId(),
                offer.getId(),
                applicant.getApplicantCategoryCode(),
                offer.getCommencementDate().getYear(),
                declared));
    if (result == null || (result.registrationNumber() == null && !declared))
      throw new IllegalStateException("Student Records did not confirm the registration number.");
    if (result.registrationNumber() != null)
      offer.assignRegistrationNumber(result.registrationNumber());
  }
}
