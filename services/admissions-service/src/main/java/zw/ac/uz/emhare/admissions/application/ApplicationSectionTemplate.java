package zw.ac.uz.emhare.admissions.application;

import java.util.ArrayList;
import java.util.List;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;

/** Default section plan for an application type. @author Tinashe K */
public record ApplicationSectionTemplate(
    String code,
    String name,
    boolean required,
    boolean repeatable,
    int minimumRecords,
    int sortOrder) {

  public static List<ApplicationSectionTemplate> defaults(ApplicationType applicationType) {
    List<ApplicationSectionTemplate> sections = new ArrayList<>();
    sections.add(section("PERSONAL_DETAILS", "Applicant details", false, 0, 10));
    sections.add(section("NEXT_OF_KIN", "Next of kin", true, 1, 20));
    sections.add(section("QUALIFICATIONS", "Qualifications", true, 1, 30));
    Integer referenceCount = fixedReferenceCount(applicationType.getCode());
    if ("MBA".equals(applicationType.getCode())) {
      sections.add(section("PRIOR_UZ_STUDY", "Prior UZ study", false, 1, 35));
      sections.add(section("PROFESSIONAL_ACHIEVEMENTS", "Professional achievements", true, 1, 38));
    }
    if (applicationType.requiresEmploymentHistory() || referenceCount != null) {
      sections.add(section("EMPLOYMENT_HISTORY", "Employment history", true, 1, 40));
    }
    if (applicationType.requiresReferees() || referenceCount != null) {
      sections.add(
          section("REFEREES", "Referees", true, referenceCount == null ? 2 : referenceCount, 50));
    }
    sections.add(section("PROGRAMME_CHOICES", "Programme choices", true, 1, 60));
    sections.add(section("DOCUMENTS", "Supporting documents", true, 0, 70));
    sections.add(section("PAYMENT", "Application fee", false, 0, 80));
    sections.add(section("REVIEW_DECLARATION", "Review and declaration", false, 0, 90));
    return List.copyOf(sections);
  }

  static Integer fixedReferenceCount(String routeCode) {
    return switch (routeCode) {
      case "POSTGRAD" -> 2;
      case "MBA", "EDUCATION" -> 3;
      default -> null;
    };
  }

  private static ApplicationSectionTemplate section(
      String code, String name, boolean repeatable, int minimumRecords, int sortOrder) {
    return new ApplicationSectionTemplate(code, name, true, repeatable, minimumRecords, sortOrder);
  }
}
