package zw.ac.uz.emhare.finance.payment.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;
import zw.ac.uz.emhare.finance.payment.*;

@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(
    name = "finance_receipts",
    uniqueConstraints = {
      @UniqueConstraint(
          name = "uk_finance_receipts_payment",
          columnNames = "application_payment_id"),
      @UniqueConstraint(name = "uk_finance_receipts_number", columnNames = "receipt_number")
    })
public class FinanceReceipt extends AuditableEntity {

  @OneToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "application_payment_id", nullable = false)
  private ApplicationPayment applicationPayment;

  @Column(name = "receipt_number", nullable = false, length = 80)
  private String receiptNumber;

  @Column(name = "document_id")
  private UUID documentId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  private FinanceReceiptStatus status;

  @Column(name = "issued_at")
  private Instant issuedAt;

  protected FinanceReceipt() {}

  public FinanceReceipt(ApplicationPayment applicationPayment, String receiptNumber) {
    this.applicationPayment = applicationPayment;
    this.receiptNumber = receiptNumber;
    this.status = FinanceReceiptStatus.PENDING_GENERATION;
  }

  public ApplicationPayment getApplicationPayment() {
    return applicationPayment;
  }

  public String getReceiptNumber() {
    return receiptNumber;
  }

  public FinanceReceiptStatus getStatus() {
    return status;
  }

  public UUID getDocumentId() {
    return documentId;
  }

  public void issue(String number, UUID storedDocument, Instant storedAt) {
    if (!receiptNumber.equals(number)
        || status == FinanceReceiptStatus.VOIDED
        || storedDocument == null
        || storedAt == null
        || documentId != null && !documentId.equals(storedDocument))
      throw new IllegalStateException("Stored document does not match the Finance receipt.");
    if (documentId == null) {
      documentId = storedDocument;
      issuedAt = storedAt;
      status = FinanceReceiptStatus.ISSUED;
    }
  }
}
