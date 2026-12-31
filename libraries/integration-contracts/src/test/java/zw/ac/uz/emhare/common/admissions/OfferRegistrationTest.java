package zw.ac.uz.emhare.common.admissions;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * @author Tinashe K
 */
class OfferRegistrationTest {
  @Test
  void carriesTheAccountAndOfferSeparatelyFromTheAssignedNumber() {
    var userId = UUID.randomUUID();
    var offerId = UUID.randomUUID();
    var request = new OfferRegistration.Request(userId, offerId, "LOCAL", 2027, true);
    assertEquals(userId, request.userId());
    assertEquals(offerId, request.offerId());
    assertTrue(request.previousStudyDeclared());
    assertNull(new OfferRegistration.Result(null).registrationNumber());
    assertEquals("R270001A", new OfferRegistration.Result("R270001A").registrationNumber());
  }

  @Test
  void rejectsMissingIdentityAndInvalidCohorts() {
    UUID id = UUID.randomUUID();
    assertThrows(
        IllegalArgumentException.class,
        () -> new OfferRegistration.Request(null, id, "LOCAL", 2027, false));
    assertThrows(
        IllegalArgumentException.class,
        () -> new OfferRegistration.Request(id, null, "LOCAL", 2027, false));
    assertThrows(
        IllegalArgumentException.class,
        () -> new OfferRegistration.Request(id, id, null, 2027, false));
    assertThrows(
        IllegalArgumentException.class,
        () -> new OfferRegistration.Request(id, id, " ", 2027, false));
    assertThrows(
        IllegalArgumentException.class,
        () -> new OfferRegistration.Request(id, id, "LOCAL", 0, false));
    assertThrows(
        IllegalArgumentException.class,
        () -> new OfferRegistration.Request(id, id, "LOCAL", 10000, false));
  }
}
