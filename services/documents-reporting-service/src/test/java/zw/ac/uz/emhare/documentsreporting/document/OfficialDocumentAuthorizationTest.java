package zw.ac.uz.emhare.documentsreporting.document;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.documentsreporting.document.api.controller.OfficialDocumentController;
import zw.ac.uz.emhare.documentsreporting.infrastructure.persistence.DocumentRegister;
import zw.ac.uz.emhare.documentsreporting.integration.CoreIdentityClient;
import zw.ac.uz.emhare.documentsreporting.security.DocumentsReportingRbacGuard;

/** Proves official-document endpoints use semantic capabilities. @author Tinashe K */
@SpringJUnitConfig(OfficialDocumentAuthorizationTest.SecurityConfiguration.class)
class OfficialDocumentAuthorizationTest {
  @Configuration
  @EnableMethodSecurity
  static class SecurityConfiguration {
    /** ADR-0023: lets @RequiresPermission's {value} resolve in this test context. */
    @Bean
    static org.springframework.security.core.annotation.AnnotationTemplateExpressionDefaults
        templateDefaults() {
      return new org.springframework.security.core.annotation
          .AnnotationTemplateExpressionDefaults();
    }

    @Bean
    OfficialDocumentService documentService() {
      return mock(OfficialDocumentService.class);
    }

    @Bean
    CoreIdentityClient coreIdentityClient() {
      return mock(CoreIdentityClient.class);
    }

    @Bean
    EmhareCurrentUserResolver currentUserResolver() {
      return new EmhareCurrentUserResolver();
    }

    @Bean("documentsRbac")
    DocumentsReportingRbacGuard documentsRbac() {
      return mock(DocumentsReportingRbacGuard.class);
    }

    @Bean
    DocumentRegister register() {
      return mock(DocumentRegister.class);
    }

    @Bean
    OfficialDocumentController controller(
        DocumentRegister register,
        OfficialDocumentService service,
        CoreIdentityClient coreIdentityClient,
        EmhareCurrentUserResolver currentUserResolver) {
      return new OfficialDocumentController(
          register, service, coreIdentityClient, currentUserResolver);
    }
  }

  @Autowired private DocumentRegister register;
  @Autowired private OfficialDocumentController controller;
  @Autowired private OfficialDocumentService service;
  @Autowired private DocumentsReportingRbacGuard rbac;
  private JwtAuthenticationToken authentication;

  @BeforeEach
  void resetBoundaries() {
    reset(service, rbac);
    authentication =
        new JwtAuthenticationToken(
            Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject(UUID.randomUUID().toString())
                .build(),
            List.of(new SimpleGrantedAuthority("ROLE_system-admin")));
    SecurityContextHolder.getContext().setAuthentication(authentication);
  }

  @AfterEach
  void clearSecurityContext() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void customRoleWithReadCapabilityCanListOfficialDocuments() {
    when(rbac.has(any(), eq("DOCUMENTS_OFFICIAL_READ"))).thenReturn(true);
    SecurityContextHolder.getContext()
        .setAuthentication(
            new JwtAuthenticationToken(
                authentication.getToken(),
                List.of(new SimpleGrantedAuthority("PERM_DOCUMENTS_OFFICIAL_READ"))));
    controller.documents(0, 25, Map.of());
    controller.counts();
    verify(register).official(0, 25, Map.of());
    verify(register).officialCounts();
  }

  @Test
  void missingCapabilityCannotReachTheDocumentService() {
    when(rbac.has(any(), eq("DOCUMENTS_OFFICIAL_READ"))).thenReturn(false);

    assertThrows(AccessDeniedException.class, () -> controller.documents(0, 25, Map.of()));
    verifyNoInteractions(service);
  }

  @Test
  void registrationReportDownloadUsesTheSameTokenIdentityThatRequestedTheReport() {
    UUID documentId = UUID.randomUUID();
    UUID requesterId = UUID.fromString(authentication.getToken().getSubject());

    controller.registrationReportDownload(authentication, documentId, "attachment");

    verify(service).registrationReportDownload(documentId, requesterId, "attachment");
  }
}
