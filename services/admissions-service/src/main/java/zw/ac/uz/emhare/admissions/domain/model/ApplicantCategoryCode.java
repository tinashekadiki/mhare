package zw.ac.uz.emhare.admissions.domain.model;

import java.util.Locale;

/** Normalization for persisted codes, including historical categories. @author Tinashe K */
public final class ApplicantCategoryCode {
  private ApplicantCategoryCode() {}

  public static String normalize(String value) {
    if (value == null || value.isBlank())
      throw new IllegalArgumentException("Applicant category is required.");
    return value.trim().toUpperCase(Locale.ROOT);
  }
}
