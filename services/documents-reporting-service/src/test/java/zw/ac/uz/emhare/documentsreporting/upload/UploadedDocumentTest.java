package zw.ac.uz.emhare.documentsreporting.upload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static zw.ac.uz.emhare.testsupport.security.WorkflowTestAuthentication.asRealmUser;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.documentsreporting.upload.domain.model.UploadedDocument;

/**
 * @author Tinashe K
 */
class UploadedDocumentTest {
  private final UUID ownerId = UUID.randomUUID();
  private final UUID uploaderId = UUID.randomUUID();

  @Test
  void recordsAnImmutableVerificationDecision() {
    UploadedDocument document = pendingDocument();
    UUID verifierId = UUID.randomUUID();
    Instant verifiedAt = Instant.parse("2026-08-08T18:00:00Z");

    document.verify(verifierId, "Identity details match the application.", 0, verifiedAt);

    assertEquals(UploadedDocument.VerificationStatus.VERIFIED, document.getVerificationStatus());
    assertEquals(verifierId, document.getVerifiedByUserId());
    assertEquals(verifiedAt, document.getVerifiedAt());
    assertThrows(
        IllegalStateException.class,
        () -> document.reject(verifierId, "A later conflicting decision.", 0, verifiedAt));
  }

  @Test
  void requiresDetailedRejectionEvidenceAndCurrentVersion() {
    UploadedDocument document = pendingDocument();
    UUID verifierId = UUID.randomUUID();
    Instant decidedAt = Instant.parse("2026-08-08T18:00:00Z");

    assertThrows(
        IllegalArgumentException.class, () -> document.reject(verifierId, "Invalid", 0, decidedAt));
    assertThrows(
        IllegalStateException.class,
        () -> document.reject(verifierId, "The identity number is unreadable.", 5, decidedAt));
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
  void onlyASysadminMayDecideTheirOwnEvidence(boolean verified) {
    var document = pendingDocument();
    Runnable decision =
        verified
            ? () -> document.verify(uploaderId, "Verified source", 0, Instant.now())
            : () -> document.reject(uploaderId, "Unreadable source document", 0, Instant.now());
    asRealmUser(
        uploaderId, "registrar", () -> assertThrows(IllegalStateException.class, decision::run));
    asRealmUser(uploaderId, "system-admin", decision);
    assertEquals(uploaderId, document.getSysadminDecisions().get("decision"));
    assertEquals(
        verified
            ? UploadedDocument.VerificationStatus.VERIFIED
            : UploadedDocument.VerificationStatus.REJECTED,
        document.getVerificationStatus());
  }

  private UploadedDocument pendingDocument() {
    return new UploadedDocument(
        UploadedDocument.OwnerType.APPLICATION,
        ownerId,
        "NATIONAL_ID",
        "identity.pdf",
        "documents",
        "uploads/identity.pdf",
        null,
        "application/pdf",
        100,
        "a".repeat(64),
        uploaderId,
        Instant.parse("2026-08-08T17:00:00Z"),
        null);
  }
}
