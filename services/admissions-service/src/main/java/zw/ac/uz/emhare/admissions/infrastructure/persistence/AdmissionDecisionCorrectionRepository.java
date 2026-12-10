package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionDecisionCorrection;

public interface AdmissionDecisionCorrectionRepository
    extends JpaRepository<AdmissionDecisionCorrection, UUID> {
  List<AdmissionDecisionCorrection> findByApplicationIdOrderByRequestedAtDesc(UUID applicationId);

  Optional<AdmissionDecisionCorrection> findByApplicationIdAndRequestId(
      UUID applicationId, UUID requestId);

  Optional<AdmissionDecisionCorrection> findByApplicationIdAndId(UUID applicationId, UUID id);

  interface PendingHandoff {
    UUID getId();

    UUID getApplicationId();

    String getApplicationNumber();

    String getOriginalStatus();

    String getEvidence();

    String getDecisionReason();

    String getRegistryAction();
  }

  @org.springframework.data.jpa.repository.Query(
      value =
          """
    SELECT c.id,c.application_id AS "applicationId",a.application_number AS "applicationNumber",c.original_status AS "originalStatus",c.evidence,c.decision_reason AS "decisionReason",c.registry_action AS "registryAction"
    FROM admission_decision_corrections c JOIN applications a ON a.id=c.application_id
    WHERE c.deleted_at IS NULL AND a.deleted_at IS NULL AND c.state=:state ORDER BY c.requested_at,c.id
    """,
      nativeQuery = true)
  List<PendingHandoff> pendingHandoffs(
      @org.springframework.data.repository.query.Param("state") String state,
      org.springframework.data.domain.Pageable pageable);

  @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
  @org.springframework.data.jpa.repository.Query(
      "select c from AdmissionDecisionCorrection c where c.id=:id")
  Optional<AdmissionDecisionCorrection> lockForHandoff(
      @org.springframework.data.repository.query.Param("id") UUID id);

  boolean existsByApplicationIdAndStateIn(UUID applicationId, List<String> states);
}
