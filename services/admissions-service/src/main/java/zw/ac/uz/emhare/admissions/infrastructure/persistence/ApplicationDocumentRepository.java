package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import zw.ac.uz.emhare.admissions.application.*;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationDocument;
import zw.ac.uz.emhare.admissions.infrastructure.messaging.model.*;

/**
 * @author Tinashe K
 */
public interface ApplicationDocumentRepository extends JpaRepository<ApplicationDocument, UUID> {
  List<ApplicationDocument>
      findAllByApplicationIdAndCurrentTrueAndDeletedAtIsNullOrderByRequirementCodeAsc(
          UUID applicationId);

  @Query(
      value =
          """
      SELECT EXISTS (
        SELECT 1 FROM applications a
         WHERE a.id = :applicationId AND a.research_case AND a.deleted_at IS NULL
           AND (EXISTS (
                 SELECT 1 FROM application_documents d
                  WHERE d.application_id = a.id AND d.document_id = :documentId
                    AND d.is_current AND d.deleted_at IS NULL
                    AND d.requirement_code <> concat('QUALIFICATION_', d.document_id))
                OR EXISTS (
                 SELECT 1 FROM applicant_qualification_sittings s
                  WHERE s.application_id = a.id AND s.document_id = :documentId
                    AND s.deleted_at IS NULL)))
      """,
      nativeQuery = true)
  boolean isCurrentResearchEvidence(UUID applicationId, UUID documentId);

  Optional<ApplicationDocument> findByDocumentIdAndCurrentTrueAndDeletedAtIsNull(UUID documentId);

  Optional<ApplicationDocument>
      findByApplicationIdAndRequirementCodeAndCurrentTrueAndDeletedAtIsNull(
          UUID applicationId, String requirementCode);
}
