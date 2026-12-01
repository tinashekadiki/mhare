package zw.ac.uz.emhare.documentsreporting.document;

import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import zw.ac.uz.emhare.documentsreporting.upload.domain.model.UploadedDocument;
import zw.ac.uz.emhare.documentsreporting.upload.infrastructure.persistence.UploadedDocumentRepository;

/**
 * Loads only verified student-owned portrait evidence from governed object storage. @author Tinashe
 * K
 */
@Component
public class StoredStudentIdentityCardPhotoLoader implements StudentIdentityCardPhotoLoader {
  private static final String STUDENT_PHOTO_DOCUMENT_TYPE = "STUDENT_PHOTO";
  private static final Set<String> SUPPORTED_IMAGE_TYPES = Set.of("image/png", "image/jpeg");

  private final UploadedDocumentRepository documentRepository;
  private final S3Client s3Client;

  public StoredStudentIdentityCardPhotoLoader(
      UploadedDocumentRepository documentRepository, S3Client s3Client) {
    this.documentRepository = documentRepository;
    this.s3Client = s3Client;
  }

  @Override
  public byte[] load(UUID photoDocumentId, UUID studentId) {
    if (photoDocumentId == null) {
      throw new IllegalStateException(
          "A verified student portrait is required for an identity card.");
    }
    UploadedDocument portrait =
        documentRepository
            .findByIdAndDeletedAtIsNull(photoDocumentId)
            .orElseThrow(
                () -> new IllegalStateException("The student portrait document is unavailable."));
    if (portrait.getOwnerType() != UploadedDocument.OwnerType.STUDENT
        || !studentId.equals(portrait.getOwnerId())
        || !STUDENT_PHOTO_DOCUMENT_TYPE.equals(portrait.getDocumentTypeCode())
        || !SUPPORTED_IMAGE_TYPES.contains(portrait.getMimeType())
        || portrait.getVerificationStatus() != UploadedDocument.VerificationStatus.VERIFIED) {
      throw new IllegalStateException(
          "The identity-card portrait must be a verified STUDENT_PHOTO owned by the student.");
    }
    GetObjectRequest.Builder request =
        GetObjectRequest.builder()
            .bucket(portrait.getStorageBucket())
            .key(portrait.getStorageKey());
    if (portrait.getStorageObjectVersion() != null
        && !portrait.getStorageObjectVersion().isBlank()) {
      request.versionId(portrait.getStorageObjectVersion());
    }
    return s3Client.getObjectAsBytes(request.build()).asByteArray();
  }
}
