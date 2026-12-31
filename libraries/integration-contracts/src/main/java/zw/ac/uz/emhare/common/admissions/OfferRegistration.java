package zw.ac.uz.emhare.common.admissions;

import java.util.UUID;

/** Registration number reservation before offer publication. @author Tinashe K */
public final class OfferRegistration {
  private OfferRegistration() {}

  public static final String PATH = "/api/student-records/offer-registration-numbers";

  public record Request(
      UUID userId,
      UUID offerId,
      String applicantCategoryCode,
      int cohortYear,
      boolean previousStudyDeclared) {
    public Request {
      if (userId == null
          || offerId == null
          || applicantCategoryCode == null
          || applicantCategoryCode.isBlank()
          || cohortYear < 1900
          || cohortYear > 9999)
        throw new IllegalArgumentException(
            "A user, offer, applicant category and cohort year are required.");
    }
  }

  /** A null number is reserved for unmatched prior study awaiting Registry review. */
  public record Result(String registrationNumber) {}
}
