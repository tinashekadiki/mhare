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
