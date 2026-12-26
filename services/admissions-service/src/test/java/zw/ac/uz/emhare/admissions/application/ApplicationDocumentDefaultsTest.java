package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * @author Tinashe K
 */
class ApplicationDocumentDefaultsTest {
  @Test
  void scopesSuggestionsToConfiguredActiveCodesWithoutBroadeningRetiredRules() {
    var defaults =
        new ApplicationDocumentDefaults(
            ApplicantCategoryFixtures.LOOKUP,
            List.of("MATURE_ENTRY", "RETIRED"),
            List.of("RETIRED"));
    var rules = defaults.requirements();
    assertThat(rules)
        .extracting(rule -> rule.code())
        .containsExactly("NATIONAL_ID", "BIRTH_CERTIFICATE", "ACADEMIC_QUALIFICATION_EVIDENCE");
    assertThat(rules.getFirst().applicantCategoryCodes()).containsExactly("MATURE_ENTRY");
    assertThat(rules.getLast().applicantCategoryCodes()).isEmpty();
    var passport =
        new ApplicationDocumentDefaults(
            ApplicantCategoryFixtures.LOOKUP, List.of(), List.of("STAFF_ROUTE"));
    assertThat(passport.requirements().getFirst().applicantCategoryCodes())
        .containsExactly("STAFF_ROUTE");
  }
}
