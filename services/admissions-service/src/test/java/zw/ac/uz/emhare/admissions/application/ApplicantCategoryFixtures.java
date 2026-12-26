package zw.ac.uz.emhare.admissions.application;

import java.util.List;
import zw.ac.uz.emhare.common.web.ApplicantCategoryLookup;
import zw.ac.uz.emhare.common.web.ApplicantCategoryLookup.Category;

/**
 * @author Tinashe K
 */
final class ApplicantCategoryFixtures {
  private ApplicantCategoryFixtures() {}

  static final List<Category> ACTIVE =
      List.of(
          new Category("LOCAL", "Local"), new Category("MATURE_ENTRY", "Mature Entry"),
          new Category("SADC", "SADC"), new Category("INTERNATIONAL", "International"),
          new Category("CLE", "Continuing legal education applicant"),
              new Category("STAFF_ROUTE", "Staff applicants"));
  static final ApplicantCategoryLookup LOOKUP =
      (page, size) -> new ApplicantCategoryLookup.Page(ACTIVE, ACTIVE.size());
  static final ApplicationDocumentDefaults DOCUMENT_DEFAULTS =
      new ApplicationDocumentDefaults(
          LOOKUP, List.of("LOCAL"), List.of("SADC", "INTERNATIONAL", "CLE"));
}
