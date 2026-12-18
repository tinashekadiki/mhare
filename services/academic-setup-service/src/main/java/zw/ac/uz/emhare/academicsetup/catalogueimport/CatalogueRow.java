package zw.ac.uz.emhare.academicsetup.catalogueimport;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/**
 * @author Tinashe K
 */
record CatalogueRow(int number, Map<String, String> cells) {
  String text(String field) {
    return cells.get(field);
  }

  String optional(String field) {
    var value = text(field);
    return value.isEmpty() ? null : value;
  }

  int durationPeriods(String field, java.util.List<String> errors) {
    try {
      var years = decimal(field);
      if (years.compareTo(new BigDecimal("0.5")) >= 0
          && years.compareTo(BigDecimal.valueOf(50)) <= 0)
        return years.multiply(BigDecimal.valueOf(2)).intValueExact();
    } catch (IllegalArgumentException | ArithmeticException invalid) {
      // Report the accepted unit and precision for both malformed and fractional values.
    }
    errors.add(field + " must be 0.5 to 50 years in half-year steps (for example 1.5).");
    return 0;
  }

  int integer(String field) {
    try {
      return Integer.parseInt(text(field));
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException(field + " must be a whole number.");
    }
  }

  BigDecimal decimal(String field) {
    try {
      return new BigDecimal(text(field));
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException(field + " must be a decimal number.");
    }
  }

  LocalDate date(String field) {
    try {
      return LocalDate.parse(text(field));
    } catch (java.time.format.DateTimeParseException e) {
      throw new IllegalArgumentException(field + " must use YYYY-MM-DD.");
    }
  }

  boolean flag(String field) {
    return switch (text(field).toLowerCase(java.util.Locale.ROOT)) {
      case "true" -> true;
      case "false" -> false;
      default -> throw new IllegalArgumentException(field + " must be true or false.");
    };
  }
}
