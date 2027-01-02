package zw.ac.uz.emhare.common.contact;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * @author Tinashe K
 */
class PhoneNumbersTest {
  @ParameterizedTest
  @ValueSource(
      strings = {
        "0771234567",
        "77 123 4567",
        "263771234567",
        "00263771234567",
        "+263 (77) 123-4567"
      })
  void defaultsToZimbabweAndNormalizesToE164(String input) {
    assertEquals("+263771234567", PhoneNumbers.required(input));
    assertEquals("+263771234567", PhoneNumbers.optional(input));
    assertEquals("771234567", PhoneNumbers.zimbabweMobile(input));
  }

  @Test
  void acceptsLandlinesAndExplicitInternationalNumbers() {
    assertEquals("+263242303211", PhoneNumbers.required("024 2303211"));
    assertEquals("+442079460958", PhoneNumbers.required("00 44 20 7946 0958"));
    assertEquals("+27821234567", PhoneNumbers.required("+27 82 123 4567"));
    assertThrows(IllegalArgumentException.class, () -> PhoneNumbers.zimbabweMobile("0242303211"));
    assertThrows(IllegalArgumentException.class, () -> PhoneNumbers.zimbabweMobile("+27821234567"));
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"  "})
  void allowsBlanksOnlyForOptionalContacts(String input) {
    assertNull(PhoneNumbers.optional(input));
    assertThrows(IllegalArgumentException.class, () -> PhoneNumbers.required(input));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "777777777777777777777777777777777777777777777777777",
        "077",
        "0700000000",
        "+99912345678",
        "call 0771234567",
        "0771234567 ext 1",
        "++263771234567",
        "+263",
        "12345678901234567890"
      })
  void rejectsMalformedOrInvalidNumbers(String input) {
    assertThrows(IllegalArgumentException.class, () -> PhoneNumbers.optional(input));
  }
}
