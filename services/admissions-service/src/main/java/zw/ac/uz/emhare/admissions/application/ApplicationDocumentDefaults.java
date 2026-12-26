package zw.ac.uz.emhare.admissions.application;

import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.admissions.application.ApplicationRouteConfigurationSummary.DocumentRequirementSummary;
import zw.ac.uz.emhare.common.web.ApplicantCategoryLookup;

/**
 * Starting rules for new routes. Staff configure applicability per route.
 *
 * @author Tinashe K
 */
@Component
final class ApplicationDocumentDefaults {
  private final ApplicantCategoryLookup categories;
  private final List<String> nationalIdCategories;
  private final List<String> passportCategories;

  ApplicationDocumentDefaults(
      ApplicantCategoryLookup categories,
      @Value("${emhare.admissions.document-defaults.national-id-categories}")
          List<String> nationalIdCategories,
      @Value("${emhare.admissions.document-defaults.passport-categories}")
          List<String> passportCategories) {
    this.categories = categories;
    this.nationalIdCategories = nationalIdCategories;
    this.passportCategories = passportCategories;
  }

  List<DocumentRequirementSummary> requirements() {
    var active = categories.active().stream().map(ApplicantCategoryLookup.Category::id).toList();
    var nationalIds = active.stream().filter(nationalIdCategories::contains).toList();
    var passports = active.stream().filter(passportCategories::contains).toList();
    var rules = new ArrayList<DocumentRequirementSummary>();
    // An empty scope applies to everyone, so omit rules with no active matches.
    if (!nationalIds.isEmpty()) {
      rules.add(
          new DocumentRequirementSummary(
              null, "NATIONAL_ID", "National ID", true, "PERSONAL_DETAILS", nationalIds, 10));
      rules.add(
          new DocumentRequirementSummary(
              null,
              "BIRTH_CERTIFICATE",
              "Birth certificate",
              true,
              "PERSONAL_DETAILS",
              nationalIds,
              20));
    }
    if (!passports.isEmpty()) {
      rules.add(
          new DocumentRequirementSummary(
              null, "PASSPORT", "Passport", true, "PERSONAL_DETAILS", passports, 30));
    }
    rules.add(
        new DocumentRequirementSummary(
            null,
            "ACADEMIC_QUALIFICATION_EVIDENCE",
            "Academic qualification evidence",
            true,
            "QUALIFICATIONS",
            List.of(),
            40));
    return List.copyOf(rules);
  }
}
