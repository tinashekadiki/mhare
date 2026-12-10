package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.admissions.application.*;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantRefereeInvitation;
import zw.ac.uz.emhare.admissions.infrastructure.messaging.model.*;

/**
 * @author Tinashe K
 */
public interface ApplicantRefereeInvitationRepository
    extends JpaRepository<ApplicantRefereeInvitation, UUID> {
  @org.springframework.data.jpa.repository.Query(
      value =
          """
      SELECT id FROM applications WHERE id = :applicationId AND deleted_at IS NULL FOR UPDATE
      """,
      nativeQuery = true)
  UUID lockApplication(UUID applicationId);

  Optional<ApplicantRefereeInvitation> findByTokenHashAndDeletedAtIsNull(String tokenHash);

  @org.springframework.data.jpa.repository.Query(
      value =
          """
      SELECT DISTINCT ON (i.referee_id) i.*
      FROM applicant_referee_invitations i
      JOIN application_referee_nominations n ON n.application_id = i.application_id
        AND n.referee_id = i.referee_id AND n.is_current AND n.deleted_at IS NULL
        AND (n.id = i.nomination_id OR (i.nomination_id IS NULL AND NOT EXISTS (
          SELECT 1 FROM application_referee_nominations previous
          WHERE previous.application_id = n.application_id AND previous.referee_id = n.referee_id
            AND previous.id <> n.id
        )))
      WHERE i.application_id = :applicationId AND i.deleted_at IS NULL
      ORDER BY i.referee_id, i.send_count DESC, i.created_at DESC, i.id DESC
      """,
      nativeQuery = true)
  List<ApplicantRefereeInvitation> currentInvitations(UUID applicationId);

  List<ApplicantRefereeInvitation>
      findAllByApplicationIdAndRefereeIdAndDeletedAtIsNullOrderByCreatedAtDesc(
          UUID applicationId, UUID refereeId);
}
