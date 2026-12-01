package zw.ac.uz.emhare.documentsreporting.document;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import zw.ac.uz.emhare.documentsreporting.upload.domain.model.UploadedDocument;
import zw.ac.uz.emhare.documentsreporting.upload.infrastructure.persistence.UploadedDocumentRepository;

/** Governed identity-card portrait loading. @author Tinashe K */
class StoredStudentIdentityCardPhotoLoaderTest {

  @Test
  void loadsVerifiedStudentPortraitWithAndWithoutAnObjectVersion() {
    var repository = mock(UploadedDocumentRepository.class);
    var s3 = mock(S3Client.class);
    UUID studentId = UUID.randomUUID();
    UUID firstId = UUID.randomUUID();
    UUID secondId = UUID.randomUUID();
    UploadedDocument firstPortrait = portrait(studentId, "image/png", "object-v1");
    UploadedDocument secondPortrait = portrait(studentId, "image/jpeg", " ");
    when(repository.findByIdAndDeletedAtIsNull(firstId)).thenReturn(Optional.of(firstPortrait));
    when(repository.findByIdAndDeletedAtIsNull(secondId)).thenReturn(Optional.of(secondPortrait));
    when(s3.getObjectAsBytes(any(GetObjectRequest.class)))
        .thenReturn(
            ResponseBytes.fromByteArray(GetObjectResponse.builder().build(), new byte[] {1, 2}));
    var loader = new StoredStudentIdentityCardPhotoLoader(repository, s3);

    assertArrayEquals(new byte[] {1, 2}, loader.load(firstId, studentId));
    assertArrayEquals(new byte[] {1, 2}, loader.load(secondId, studentId));
  }

  @Test
  void rejectsMissingOrUngovernedPortraitsBeforeReadingStorage() {
    var repository = mock(UploadedDocumentRepository.class);
    var s3 = mock(S3Client.class);
    var loader = new StoredStudentIdentityCardPhotoLoader(repository, s3);
    UUID studentId = UUID.randomUUID();
    UUID missingId = UUID.randomUUID();
    when(repository.findByIdAndDeletedAtIsNull(missingId)).thenReturn(Optional.empty());

    assertThrows(IllegalStateException.class, () -> loader.load(null, studentId));
    assertThrows(IllegalStateException.class, () -> loader.load(missingId, studentId));

    for (UploadedDocument invalid :
        java.util.List.of(
            portrait(
                UploadedDocument.OwnerType.APPLICATION,
                studentId,
                "STUDENT_PHOTO",
                "image/png",
                UploadedDocument.VerificationStatus.VERIFIED),
            portrait(
                UploadedDocument.OwnerType.STUDENT,
                UUID.randomUUID(),
                "STUDENT_PHOTO",
                "image/png",
                UploadedDocument.VerificationStatus.VERIFIED),
            portrait(
                UploadedDocument.OwnerType.STUDENT,
                studentId,
                "NATIONAL_ID",
                "image/png",
                UploadedDocument.VerificationStatus.VERIFIED),
            portrait(
                UploadedDocument.OwnerType.STUDENT,
                studentId,
                "STUDENT_PHOTO",
                "image/gif",
                UploadedDocument.VerificationStatus.VERIFIED),
            portrait(
                UploadedDocument.OwnerType.STUDENT,
                studentId,
                "STUDENT_PHOTO",
                "image/png",
                UploadedDocument.VerificationStatus.PENDING))) {
      UUID id = UUID.randomUUID();
      when(repository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(invalid));
      assertThrows(IllegalStateException.class, () -> loader.load(id, studentId));
    }
    verify(s3, never()).getObjectAsBytes(any(GetObjectRequest.class));
  }

  private UploadedDocument portrait(UUID studentId, String mimeType, String objectVersion) {
    UploadedDocument portrait =
        portrait(
            UploadedDocument.OwnerType.STUDENT,
            studentId,
            "STUDENT_PHOTO",
            mimeType,
            UploadedDocument.VerificationStatus.VERIFIED);
    when(portrait.getStorageBucket()).thenReturn("student-documents");
    when(portrait.getStorageKey()).thenReturn("students/portrait.png");
    when(portrait.getStorageObjectVersion()).thenReturn(objectVersion);
    return portrait;
  }

  private UploadedDocument portrait(
      UploadedDocument.OwnerType ownerType,
      UUID ownerId,
      String documentType,
      String mimeType,
      UploadedDocument.VerificationStatus verificationStatus) {
    UploadedDocument portrait = mock(UploadedDocument.class);
    when(portrait.getOwnerType()).thenReturn(ownerType);
    when(portrait.getOwnerId()).thenReturn(ownerId);
    when(portrait.getDocumentTypeCode()).thenReturn(documentType);
    when(portrait.getMimeType()).thenReturn(mimeType);
    when(portrait.getVerificationStatus()).thenReturn(verificationStatus);
    return portrait;
  }
}
