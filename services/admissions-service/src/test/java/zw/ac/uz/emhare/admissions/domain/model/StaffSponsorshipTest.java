package zw.ac.uz.emhare.admissions.domain.model;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * @author Tinashe K
 */
class StaffSponsorshipTest {
  @Test
  void distinguishesUnknownAndNegativeDeclarationsFromEmploymentAndDependency() {
    for (var sponsorship :
        java.util.List.of(
            new StaffSponsorship(null, null, null, null),
            new StaffSponsorship(false, false, "  ", ""),
            new StaffSponsorship(true, false, " EC1 ", null),
            new StaffSponsorship(false, true, "EC1", " Child "),
            new StaffSponsorship(true, true, "EC1", "Spouse")))
      assertDoesNotThrow(sponsorship::validateDeclaration);
    assertEquals("Child", new StaffSponsorship(false, true, "EC1", " Child ").relationship());
    for (var invalid :
        java.util.List.of(
            new StaffSponsorship(true, false, null, null),
            new StaffSponsorship(false, true, null, "Child"),
            new StaffSponsorship(false, true, "EC1", null),
            new StaffSponsorship(false, false, null, "Child"),
            new StaffSponsorship(null, null, "EC1", null))) {
      assertThrows(IllegalArgumentException.class, invalid::validateDeclaration);
    }
  }
}
