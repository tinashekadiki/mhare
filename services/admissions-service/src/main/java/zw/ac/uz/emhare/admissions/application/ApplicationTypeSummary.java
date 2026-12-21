package zw.ac.uz.emhare.admissions.application;

import java.util.UUID;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;

/**
 * @author Tinashe K
 */
public record ApplicationTypeSummary(
    UUID id,
    String code,
    String name,
    boolean requiresEmploymentHistory,
    boolean requiresReferees,
    UUID financeFeeStructureId,
    String financeFeeStructureCode,
    String financeFeeStructureName,
    boolean active,
    boolean archived,
    String feePolicyStatus,
    Boolean hasHistory,
    long version) {

  static ApplicationTypeSummary from(ApplicationType applicationType) {
    return from(applicationType, null);
  }

  static ApplicationTypeSummary from(ApplicationType applicationType, Boolean hasHistory) {
    return new ApplicationTypeSummary(
        applicationType.getId(),
        applicationType.getCode(),
        applicationType.getName(),
        applicationType.requiresEmploymentHistory(),
        applicationType.requiresReferees(),
        applicationType.getFinanceFeeStructureId(),
        applicationType.getFinanceFeeStructureCode(),
        applicationType.getFinanceFeeStructureName(),
        applicationType.isActive(),
        applicationType.isArchived(),
        applicationType.getFeePolicyStatus(),
        hasHistory,
        applicationType.getVersion());
  }
}
