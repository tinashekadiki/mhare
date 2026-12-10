package zw.ac.uz.emhare.common.admissions;

import java.time.LocalDate;
import java.util.UUID;

/**
 * A calendar exception overrides only the dates explicitly supplied for one programme. @author
 * Tinashe K
 */
public record ProgrammeOfferDates(
    UUID programmeId,
    LocalDate registrationDate,
    LocalDate orientationDate,
    LocalDate commencementDate,
    Long version) {
  public record Dates(
      LocalDate registrationDate, LocalDate orientationDate, LocalDate commencementDate) {
    public Dates {
      if (commencementDate != null
          && ((registrationDate != null && registrationDate.isAfter(commencementDate))
              || (orientationDate != null && orientationDate.isAfter(commencementDate))))
        throw new IllegalArgumentException(
            "Registration and orientation must be on or before commencement.");
    }
  }

  public Dates resolve(LocalDate registration, LocalDate orientation, LocalDate commencement) {
    return new Dates(
        registrationDate != null ? registrationDate : registration,
        orientationDate != null ? orientationDate : orientation,
        commencementDate != null ? commencementDate : commencement);
  }

  public boolean inheritsEveryDate() {
    return registrationDate == null && orientationDate == null && commencementDate == null;
  }
}
