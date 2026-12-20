package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionDecisionCorrection;

public interface AdmissionDecisionCorrectionRepository
    extends JpaRepository<AdmissionDecisionCorrection, UUID> {
  Optional<AdmissionDecisionCorrection> findFirstByApplicationIdAndStateInOrderByRequestedAtDesc(
      UUID applicationId, List<String> states);

  Optional<AdmissionDecisionCorrection> findByApplicationIdAndRequestId(
      UUID applicationId, UUID requestId);

  Optional<AdmissionDecisionCorrection> findByApplicationIdAndId(UUID applicationId, UUID id);

  @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
  @org.springframework.data.jpa.repository.Query(
      "select c from AdmissionDecisionCorrection c where c.id=:id")
  Optional<AdmissionDecisionCorrection> lockForHandoff(
      @org.springframework.data.repository.query.Param("id") UUID id);

  boolean existsByApplicationIdAndStateIn(UUID applicationId, List<String> states);
}
