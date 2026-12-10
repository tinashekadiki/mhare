package zw.ac.uz.emhare.documentsreporting.upload.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.documentsreporting.infrastructure.messaging.model.*;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.projection.model.*;
import zw.ac.uz.emhare.documentsreporting.upload.*;
import zw.ac.uz.emhare.documentsreporting.upload.domain.model.*;
import zw.ac.uz.emhare.documentsreporting.upload.domain.model.UploadedDocument;

/**
 * @author Tinashe K
 */
public interface UploadedDocumentRepository extends JpaRepository<UploadedDocument, UUID> {
  Optional<UploadedDocument> findByOwnerTypeAndOwnerIdAndChecksumSha256AndDeletedAtIsNull(
      UploadedDocument.OwnerType ownerType, UUID ownerId, String checksumSha256);

  Optional<UploadedDocument> findByIdAndDeletedAtIsNull(UUID id);

  List<UploadedDocument> findAllByDeletedAtIsNullOrderByUploadedAtDesc();

  List<UploadedDocument> findAllByUploadedByUserIdAndDeletedAtIsNullOrderByUploadedAtDesc(
      UUID uploadedByUserId);

  List<UploadedDocument> findAllByOwnerTypeAndOwnerIdAndDeletedAtIsNullOrderByUploadedAtDesc(
      UploadedDocument.OwnerType ownerType, UUID ownerId);

  List<UploadedDocument>
      findAllByOwnerTypeAndOwnerIdAndUploadedByUserIdAndDeletedAtIsNullOrderByUploadedAtDesc(
          UploadedDocument.OwnerType ownerType, UUID ownerId, UUID uploadedByUserId);
}
