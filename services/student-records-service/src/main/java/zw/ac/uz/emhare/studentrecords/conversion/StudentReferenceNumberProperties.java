package zw.ac.uz.emhare.studentrecords.conversion;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * @author Tinashe K
 */
@Component
@ConfigurationProperties(prefix = "emhare.reference-numbers.student")
public class StudentReferenceNumberProperties {

  private static final String SAFE_CHECK_LETTERS = "ACDEFHJKMNPRTUVWXY";

  private String localPrefix = "R";
  private String foreignPrefix = "FR";
  private String localCategoryCodes = "LOCAL";
  private int yearDigits = 2;
  private int serialDigits = 4;
  private String checkLetters = SAFE_CHECK_LETTERS;
  private String format = "{prefix}{year}{serial}{check}";

  public String prefixFor(String applicantCategoryCode) {
    String normalizedCategory =
        required(applicantCategoryCode, "Applicant category").toUpperCase(Locale.ROOT);
    Set<String> localCategories =
        Arrays.stream(required(localCategoryCodes, "Local category codes").split(","))
            .map(String::trim)
            .filter(value -> !value.isEmpty())
            .map(value -> value.toUpperCase(Locale.ROOT))
            .collect(Collectors.toUnmodifiableSet());
    return required(
            localCategories.contains(normalizedCategory) ? localPrefix : foreignPrefix,
            "Student number prefix")
        .toUpperCase(Locale.ROOT);
  }

  long capacity() {
    if (yearDigits < 1 || yearDigits > 4) {
      throw new IllegalStateException("Student number year digits must be between 1 and 4.");
    }
    if (serialDigits < 1 || serialDigits > 9) {
      throw new IllegalStateException("Student number serial digits must be between 1 and 9.");
    }
    return Math.multiplyExact(powerOfTen(serialDigits), validateCheckLetters().length());
  }

  public String format(String prefix, int cohortYear, long slot) {
    long totalCapacity = capacity();
    String safeCheckLetters = checkLetters.trim().toUpperCase(Locale.ROOT);
    long serialRange = powerOfTen(serialDigits);
    if (slot < 0 || slot >= totalCapacity) {
      throw new IllegalStateException(
          "Student number capacity is exhausted for " + prefix + cohortYear + ".");
    }
    long serialValue = slot % serialRange;
    char checkLetter = safeCheckLetters.charAt((int) (slot / serialRange));
    String year = "%0" + yearDigits + "d";
    year =
        String.format(Locale.ROOT, year, Math.floorMod(cohortYear, (int) powerOfTen(yearDigits)));
    String serial = String.format(Locale.ROOT, "%0" + serialDigits + "d", serialValue);
    String configuredFormat = required(format, "Student number format");
    for (String placeholder : Set.of("{prefix}", "{year}", "{serial}", "{check}")) {
      if (!configuredFormat.contains(placeholder)) {
        throw new IllegalStateException("Student number format must contain " + placeholder + ".");
      }
    }
    return configuredFormat
        .replace("{prefix}", required(prefix, "Student number prefix"))
        .replace("{year}", year)
        .replace("{serial}", serial)
        .replace("{check}", Character.toString(checkLetter));
  }

  private String validateCheckLetters() {
    String alphabet = required(checkLetters, "Student number check letters");
    if (!alphabet.matches("[A-Za-z]+")) {
      throw new IllegalStateException("Student number check letters must be ASCII letters.");
    }
    String normalized = alphabet.toUpperCase(Locale.ROOT);
    if (normalized.chars().distinct().count() != normalized.length()) {
      throw new IllegalStateException("Student number check letters must be unique.");
    }
    if (normalized.chars().anyMatch(letter -> SAFE_CHECK_LETTERS.indexOf(letter) < 0)) {
      throw new IllegalStateException(
          "Student number check letters cannot contain visually ambiguous letters.");
    }
    return normalized;
  }

  private static long powerOfTen(int digits) {
    long value = 1;
    for (int index = 0; index < digits; index++) value = Math.multiplyExact(value, 10);
    return value;
  }

  private static String required(String value, String label) {
    if (value == null || value.isBlank()) throw new IllegalStateException(label + " is required.");
    return value.trim();
  }

  public void setLocalPrefix(String localPrefix) {
    this.localPrefix = localPrefix;
  }

  public void setForeignPrefix(String foreignPrefix) {
    this.foreignPrefix = foreignPrefix;
  }

  public void setLocalCategoryCodes(String localCategoryCodes) {
    this.localCategoryCodes = localCategoryCodes;
  }

  public void setYearDigits(int yearDigits) {
    this.yearDigits = yearDigits;
  }

  public void setSerialDigits(int serialDigits) {
    this.serialDigits = serialDigits;
  }

  public void setCheckLetters(String checkLetters) {
    this.checkLetters = checkLetters;
  }

  public void setFormat(String format) {
    this.format = format;
  }
}
