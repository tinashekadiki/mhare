package zw.ac.uz.emhare.admissions.application;

import java.util.List;
import java.util.UUID;

/**
 * @author Tinashe K
 */
public record ApplicationRouteConfigurationSummary(
    UUID applicationTypeId,
    String code,
    String name,
    boolean active,
    boolean researchOnly,
    boolean referenceLetterRequired,
    boolean readyForActivation,
    List<String> readinessBlockers,
    List<String> mandatorySectionCodes,
    Integer fixedReferenceCount,
    int activeProgrammeCount,
    List<ProgrammeMappingSummary> programmes,
    List<SectionSummary> sections,
    List<ApplicationStartOptionsSummary.ApplicationSectionOption> suggestedSections,
    int requiredDocumentCount,
    List<DocumentRequirementSummary> documents,
    String feePolicyStatus,
    long version) {

  public record ProgrammeMappingSummary(
      UUID programmeId, String programmeCode, String programmeName) {}

  public record SectionSummary(
      UUID id,
      String code,
      String name,
      boolean required,
      boolean repeatable,
      int minimumRecords,
      int sortOrder) {}

  public record DocumentRequirementSummary(
      UUID id,
      String code,
      String name,
      boolean required,
      String captureSectionCode,
      List<String> applicantCategoryCodes,
      int sortOrder) {}
}
