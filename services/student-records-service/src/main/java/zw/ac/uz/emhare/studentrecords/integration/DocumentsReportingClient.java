package zw.ac.uz.emhare.studentrecords.integration;

import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;
import zw.ac.uz.emhare.studentrecords.integration.http.DocumentsReportingHttpService;

/** Validates student portrait evidence through the owning service. @author Tinashe K */
@Component
public class DocumentsReportingClient {
  private static final Set<String> SUPPORTED_PORTRAIT_TYPES = Set.of("image/jpeg", "image/png");
  private final DocumentsReportingHttpService documentsReportingHttpService;

  public DocumentsReportingClient(DocumentsReportingHttpService documentsReportingHttpService) {
    this.documentsReportingHttpService = documentsReportingHttpService;
  }

  public UUID requireVerifiedStudentPhoto(UUID documentId, UUID studentId, UUID userId) {
    UploadedDocumentSnapshot document = get(documentId);
    if (!"STUDENT".equals(document.ownerType())
        || !studentId.equals(document.ownerId())
        || !"STUDENT_PHOTO".equals(document.documentTypeCode())
        || !SUPPORTED_PORTRAIT_TYPES.contains(document.mimeType())
        || !"VERIFIED".equals(document.verificationStatus())
        || (!userId.equals(document.uploadedByUserId())
            && !authenticatedKeycloakUserId().equals(document.uploadedByUserId()))) {
      throw new IllegalArgumentException(
          "Select a verified JPG or PNG STUDENT_PHOTO uploaded for this student record.");
    }
    return document.id();
  }

  private UploadedDocumentSnapshot get(UUID documentId) {
    try {
      UploadedDocumentSnapshot document =
          documentsReportingHttpService.getUploadedDocument(bearerAuthorization(), documentId);
      if (document == null) {
        throw new ServiceDependencyUnavailableException(
            "Documents and Reporting returned an empty portrait record.", null);
      }
      return document;
    } catch (ServiceDependencyUnavailableException exception) {
      throw exception;
    } catch (RestClientResponseException exception) {
      if (exception.getStatusCode().is4xxClientError()) {
        throw new AccessDeniedException(
            "The portrait document is unavailable to this student.", exception);
      }
      throw unavailable(exception);
    } catch (RestClientException exception) {
      throw unavailable(exception);
    }
  }

  private String bearerAuthorization() {
    return "Bearer " + currentAuthentication().getToken().getTokenValue();
  }

  private UUID authenticatedKeycloakUserId() {
    try {
      return UUID.fromString(currentAuthentication().getToken().getSubject());
    } catch (IllegalArgumentException exception) {
      throw new IllegalStateException(
          "The authenticated user has no stable Keycloak identifier.", exception);
    }
  }

  private JwtAuthenticationToken currentAuthentication() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication instanceof JwtAuthenticationToken jwtAuthenticationToken) {
      return jwtAuthenticationToken;
    }
    throw new IllegalStateException(
        "JWT authentication is required for governed portrait validation.");
  }

  private ServiceDependencyUnavailableException unavailable(Throwable cause) {
    return new ServiceDependencyUnavailableException(
        "Documents and Reporting is unavailable, so the portrait cannot be linked safely.", cause);
  }

  public record UploadedDocumentSnapshot(
      UUID id,
      String ownerType,
      UUID ownerId,
      String documentTypeCode,
      String originalFileName,
      String mimeType,
      long fileSizeBytes,
      String checksumSha256,
      UUID uploadedByUserId,
      String uploadedAt,
      String verificationStatus,
      UUID verifiedByUserId,
      String verifiedAt,
      String verificationComment,
      String rejectionReason,
      UUID replacesDocumentId,
      String extractionStatus,
      long version) {}
}
