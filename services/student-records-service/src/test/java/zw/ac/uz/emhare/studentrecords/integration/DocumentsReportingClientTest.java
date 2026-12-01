package zw.ac.uz.emhare.studentrecords.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import zw.ac.uz.emhare.studentrecords.integration.DocumentsReportingClient.UploadedDocumentSnapshot;
import zw.ac.uz.emhare.studentrecords.integration.http.DocumentsReportingHttpService;

/** Proves portrait validation preserves the student's bearer identity. @author Tinashe K */
class DocumentsReportingClientTest {
  private final DocumentsReportingHttpService http = mock(DocumentsReportingHttpService.class);
  private final DocumentsReportingClient client = new DocumentsReportingClient(http);

  @AfterEach
  void clearSecurityContext() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void validatesTheOwnedVerifiedPortraitUsingTheCurrentStudentBearerToken() {
    UUID documentId = UUID.randomUUID();
    UUID studentId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    UUID keycloakUserId = authenticate("student-token");
    when(http.getUploadedDocument("Bearer student-token", documentId))
        .thenReturn(
            new UploadedDocumentSnapshot(
                documentId,
                "STUDENT",
                studentId,
                "STUDENT_PHOTO",
                "portrait.jpg",
                "image/jpeg",
                1024,
                "checksum",
                keycloakUserId,
                "2026-09-02T08:00:00Z",
                "VERIFIED",
                UUID.randomUUID(),
                "2026-09-02T08:01:00Z",
                "Verified",
                null,
                null,
                null,
                1));

    assertThat(client.requireVerifiedStudentPhoto(documentId, studentId, userId))
        .isEqualTo(documentId);
    verify(http).getUploadedDocument("Bearer student-token", documentId);
  }

  @Test
  void missingJwtCannotDegradeIntoAnonymousPortraitAccess() {
    assertThatThrownBy(
            () ->
                client.requireVerifiedStudentPhoto(
                    UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("JWT authentication");
  }

  private UUID authenticate(String tokenValue) {
    UUID keycloakUserId = UUID.randomUUID();
    Jwt jwt =
        Jwt.withTokenValue(tokenValue)
            .header("alg", "none")
            .subject(keycloakUserId.toString())
            .build();
    SecurityContextHolder.getContext()
        .setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
    return keycloakUserId;
  }
}
