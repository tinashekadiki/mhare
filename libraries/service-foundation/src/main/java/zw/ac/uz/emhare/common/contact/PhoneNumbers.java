package zw.ac.uz.emhare.common.contact;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.Phonenumber.PhoneNumber;
import java.util.regex.Pattern;

/** Contact numbers are stored in E.164 format. @author Tinashe K */
public final class PhoneNumbers {
  private static final PhoneNumberUtil NUMBERS = PhoneNumberUtil.getInstance();
  private static final Pattern INPUT = Pattern.compile("\\+?[0-9(). \\p{Zs}-]+");
  private static final String INVALID =
      "Enter a valid phone number with the country code for numbers outside Zimbabwe.";

  private PhoneNumbers() {}

  public static String optional(String value) {
    return value == null || value.isBlank() ? null : required(value);
  }

  public static String required(String value) {
    var number = parse(value);
    return NUMBERS.format(number, PhoneNumberUtil.PhoneNumberFormat.E164);
  }

  public static String zimbabweMobile(String value) {
    var number = parse(value);
    if (!NUMBERS.isValidNumberForRegion(number, "ZW")
        || NUMBERS.getNumberType(number) != PhoneNumberUtil.PhoneNumberType.MOBILE)
      throw new IllegalArgumentException("Enter a Zimbabwean mobile number.");
    return NUMBERS.getNationalSignificantNumber(number);
  }

  private static PhoneNumber parse(String value) {
    String input = value == null ? "" : value.strip();
    if (input.length() > 50 || !INPUT.matcher(input).matches())
      throw new IllegalArgumentException(INVALID);
    try {
      var number = NUMBERS.parse(input.replaceFirst("^00", "+"), "ZW");
      if (NUMBERS.isValidNumber(number)
          && NUMBERS.format(number, PhoneNumberUtil.PhoneNumberFormat.E164).length() <= 16)
        return number;
    } catch (NumberParseException ignored) {
      // Keep the submitted contact out of error messages.
    }
    throw new IllegalArgumentException(INVALID);
  }
}
