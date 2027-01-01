package zw.ac.uz.emhare.documentsreporting.document.api.controller;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.documentsreporting.document.*;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.GeneratedDocumentRepository;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument;
import zw.ac.uz.emhare.documentsreporting.document.infrastructure.persistence.model.GeneratedDocument.RegistrationReportOutputFormat;
import zw.ac.uz.emhare.documentsreporting.integration.CoreIdentityClient;
import zw.ac.uz.emhare.documentsreporting.integration.CoreIdentityClient.*;

/**
 * @author Tinashe K
 */
class ReportDeliveryTest {
  @Test
  void servesTheStoredPdfAndOnlyRendersAnAlternateFormatForItsOwner() throws Exception {
    var docs = mock(GeneratedDocumentRepository.class);
    var renderer = mock(RegistrationOperationalReportRenderer.class);
    var storage = mock(S3Client.class);
    var users = new EmhareCurrentUserResolver();
    var target = new RegistrationReportFileController(docs, renderer, users, storage);
    var owner = UUID.randomUUID();
    var id = UUID.randomUUID();
    var actor =
        new JwtAuthenticationToken(
            Jwt.withTokenValue("token").subject(owner.toString()).header("alg", "none").build());
    var document = mock(GeneratedDocument.class);
    when(docs.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(document));
    assertThatThrownBy(() -> target.file(id, "pdf", actor))
        .isInstanceOf(ResponseStatusException.class);
    when(document.getDocumentType()).thenReturn(GeneratedDocument.DocumentType.REGISTRATION_REPORT);
    when(document.getOwnerUserId()).thenReturn(id);
    assertThatThrownBy(() -> target.file(id, "pdf", actor))
        .isInstanceOf(ResponseStatusException.class);
    when(document.getOwnerUserId())
        .thenReturn(users.fromAuthentication(actor).orElseThrow().auditUserId());
    assertThatThrownBy(() -> target.file(id, "pdf", actor))
        .isInstanceOf(ResponseStatusException.class);
    verifyNoInteractions(storage, renderer);
    when(document.getStatus()).thenReturn(GeneratedDocument.Status.STORED);
    when(document.getRegistrationReportOutputFormat())
        .thenReturn(RegistrationReportOutputFormat.PDF);
    when(document.getStorageBucket()).thenReturn("reports");
    when(document.getStorageKey()).thenReturn("key");
    when(storage.getObjectAsBytes(
            org.mockito.ArgumentMatchers.<Consumer<GetObjectRequest.Builder>>any()))
        .thenAnswer(
            call -> {
              var builder = GetObjectRequest.builder();
              call.<Consumer<GetObjectRequest.Builder>>getArgument(0).accept(builder);
              assertThat(builder.build().key()).isEqualTo("key");
              return ResponseBytes.fromByteArray(
                  GetObjectResponse.builder().build(), new byte[] {7});
            });
    assertThat(target.file(id, "pdf", actor).getBody()).containsExactly(7);
    verifyNoInteractions(renderer);
    when(renderer.render(document, RegistrationReportOutputFormat.XLSX))
        .thenReturn(
            new RegistrationOperationalReportRenderer.RenderedDocument(new byte[] {3}, "xlsx", 1));
    assertThat(target.file(id, "xlsx", actor).getBody()).containsExactly(3);
    var reports = mock(ModuleReportService.class);
    var identity = mock(CoreIdentityClient.class);
    var module = new ModuleReportController(null, users, reports, identity);
    module.tables(actor);
    verify(reports).tables(actor);
    assertThat(module.subject(actor, "finance")).isEqualTo(actor.getName());
    when(identity.syncCurrentUser(actor))
        .thenReturn(
            new CoreCurrentUserProfile(null, List.of(), null),
            new CoreCurrentUserProfile(
                null, List.of(), new AuthorizationAccessSummary(owner, List.of(), 1L)),
            new CoreCurrentUserProfile(
                null, List.of(), new AuthorizationAccessSummary(owner, List.of(), 2L)));
    var legacy = module.subject(actor, "table-payments");
    var first = module.subject(actor, "table-payments");
    assertThat(module.subject(actor, "table-payments")).isNotIn(legacy, first);
    module.catalogue(actor);
    verify(reports).catalogue(actor);
    java.util.function.IntConsumer progress = ignored -> {};
    module.render(id, actor, "finance", Map.of(), progress);
    verify(reports).render(actor, "finance", Map.of(), progress);
  }
}
