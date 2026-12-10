package zw.ac.uz.emhare.documentsreporting.upload;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import zw.ac.uz.emhare.documentsreporting.upload.api.controller.ConfidentialReferenceStorageController;

/** Verifies the service-to-service boundary for unredacted referee letters. @author Tinashe K */
@SpringJUnitConfig(ConfidentialReferenceStorageAuthorizationTest.ConfigurationForStorage.class)
@TestPropertySource(properties = "emhare.documents.admissions-service-client-id=admissions-test")
class ConfidentialReferenceStorageAuthorizationTest {
  @Configuration
  @EnableMethodSecurity
  static class ConfigurationForStorage {
    @Bean
    UploadedDocumentService documents() {
      return mock(UploadedDocumentService.class);
    }

    @Bean
    ConfidentialReferenceStorageController controller(UploadedDocumentService documents) {
      return new ConfidentialReferenceStorageController(documents);
    }
  }

  @Autowired ConfidentialReferenceStorageController controller;
  @Autowired UploadedDocumentService documents;

  @AfterEach
  void clearIdentity() {
    SecurityContextHolder.clearContext();
    reset(documents);
  }

  private void signIn(String client, String username) {
    var jwt =
        Jwt.withTokenValue("fixture")
            .header("alg", "none")
            .subject(UUID.randomUUID().toString())
            .claim("azp", client)
            .claim("preferred_username", username)
            .build();
    SecurityContextHolder.getContext()
        .setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
  }

  @Test
  void acceptsOnlyTheConfiguredAdmissionsServiceAccount() {
    var invitation = UUID.randomUUID();
    var letter = new MockMultipartFile("file", "reference.pdf", "application/pdf", new byte[] {1});
    signIn("admissions-test", "human-reviewer");
    assertThrows(AccessDeniedException.class, () -> controller.storeLetter(invitation, letter));
    signIn("other-service", "service-account-other-service");
    assertThrows(AccessDeniedException.class, () -> controller.storeLetter(invitation, letter));
    verifyNoInteractions(documents);
    signIn("admissions-test", "service-account-admissions-test");
    controller.storeLetter(invitation, letter);
    verify(documents).storeRefereeLetter(invitation, letter);
  }
}
