package zw.ac.uz.emhare.finance.api.controller;

import static zw.ac.uz.emhare.common.persistence.CompactRecord.field;

import jakarta.persistence.EntityManager;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.persistence.CompactRecord;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.finance.billing.domain.model.FinanceBillingEvent;
import zw.ac.uz.emhare.finance.billing.domain.model.FinanceBillingPolicy;
import zw.ac.uz.emhare.finance.billing.domain.model.FinanceInvoice;
import zw.ac.uz.emhare.finance.catalogue.domain.model.FinanceFeeCatalogue;
import zw.ac.uz.emhare.finance.catalogue.domain.model.FinanceFeeRule;
import zw.ac.uz.emhare.finance.catalogue.domain.model.FinanceFeeStructure;
import zw.ac.uz.emhare.finance.catalogue.domain.model.FinanceStudentDiscountRule;
import zw.ac.uz.emhare.finance.catalogue.infrastructure.persistence.FinanceFeeRuleRepository;
import zw.ac.uz.emhare.finance.clearance.domain.model.StudentFinancialClearancePolicy;
import zw.ac.uz.emhare.finance.collections.GovernedFinanceCollectionsService;
import zw.ac.uz.emhare.finance.collections.domain.model.FinanceCreditNote;
import zw.ac.uz.emhare.finance.collections.domain.model.StudentAccountPayment;
import zw.ac.uz.emhare.finance.collections.domain.model.StudentPaymentAllocation;
import zw.ac.uz.emhare.finance.collections.domain.model.StudentPaymentAllocationReversal;
import zw.ac.uz.emhare.finance.collections.domain.model.StudentPaymentReceipt;
import zw.ac.uz.emhare.finance.collections.domain.model.StudentPaymentReversal;
import zw.ac.uz.emhare.finance.payment.domain.model.ApplicationPaymentReference;
import zw.ac.uz.emhare.finance.payment.domain.model.EcoCashAttempt;
import zw.ac.uz.emhare.finance.payment.domain.model.ExchangeRate;
import zw.ac.uz.emhare.finance.student.domain.model.StudentFinanceAccount;

/** Details and recorded revisions for the service's administrative registers. @author Tinashe K */
@RestController
@Transactional(readOnly = true)
@RequestMapping("/api/finance/compact-records")
public class CompactRegisterController {
  private static final Map<String, CompactRecord> RECORDS =
      Map.ofEntries(
          Map.entry(
              "fee-catalogues",
              CompactRecord.of(
                  FinanceFeeCatalogue.class,
                  "Fee definition",
                  field("Name", FinanceFeeCatalogue::getName),
                  field("Code", FinanceFeeCatalogue::getCode),
                  field("Status", FinanceFeeCatalogue::getStatus),
                  field("Description", FinanceFeeCatalogue::getDescription),
                  field("Charge type", FinanceFeeCatalogue::getChargeType),
                  field("Receivable account code", FinanceFeeCatalogue::getReceivableAccountCode),
                  field("Revenue account code", FinanceFeeCatalogue::getRevenueAccountCode),
                  field("Tax code", FinanceFeeCatalogue::getTaxCode),
                  field("Base currency code", FinanceFeeCatalogue::getBaseCurrencyCode),
                  field("Activated at", FinanceFeeCatalogue::getActivatedAt))),
          Map.entry(
              "fee-rules",
              CompactRecord.of(
                  FinanceFeeRule.class,
                  "Fee price rule",
                  field("Status", FinanceFeeRule::getStatus),
                  field("Rule version", FinanceFeeRule::getRuleVersion),
                  field("Structure line number", FinanceFeeRule::getStructureLineNumber),
                  field("Structure line description", FinanceFeeRule::getStructureLineDescription),
                  field("Transaction currency code", FinanceFeeRule::getTransactionCurrencyCode),
                  field("Transaction amount", FinanceFeeRule::getTransactionAmount),
                  field("Base currency code", FinanceFeeRule::getBaseCurrencyCode),
                  field("Base amount", FinanceFeeRule::getBaseAmount),
                  field("Rating status", FinanceFeeRule::getRatingStatus),
                  field("Effective from", FinanceFeeRule::getEffectiveFrom))),
          Map.entry(
              "fee-structures",
              CompactRecord.of(
                  FinanceFeeStructure.class,
                  "Fee structure",
                  field("Name", FinanceFeeStructure::getName),
                  field("Code", FinanceFeeStructure::getCode),
                  field("Status", FinanceFeeStructure::getStatus),
                  field("Description", FinanceFeeStructure::getDescription),
                  field("Fee context", FinanceFeeStructure::getFeeContext),
                  field("Scope type", FinanceFeeStructure::getScopeType),
                  field("Scope reference code", FinanceFeeStructure::getScopeReferenceCode),
                  field("Scope reference name", FinanceFeeStructure::getScopeReferenceName),
                  field("Programme level code", FinanceFeeStructure::getProgrammeLevelCode),
                  field("Programme level name", FinanceFeeStructure::getProgrammeLevelName))),
          Map.entry(
              "student-discount-rules",
              CompactRecord.of(
                  FinanceStudentDiscountRule.class,
                  "Student discount rule",
                  field("Name", FinanceStudentDiscountRule::getName),
                  field("Programme name", FinanceStudentDiscountRule::getProgrammeName),
                  field("Programme code", FinanceStudentDiscountRule::getProgrammeCode),
                  field("Code", FinanceStudentDiscountRule::getCode),
                  field("Status", FinanceStudentDiscountRule::getStatus),
                  field("Scope type", FinanceStudentDiscountRule::getScopeType),
                  field("Scope reference code", FinanceStudentDiscountRule::getScopeReferenceCode),
                  field("Scope reference name", FinanceStudentDiscountRule::getScopeReferenceName),
                  field("Scope depth", FinanceStudentDiscountRule::getScopeDepth),
                  field("Academic unit code", FinanceStudentDiscountRule::getAcademicUnitCode))),
          Map.entry(
              "billing-events",
              CompactRecord.of(
                  FinanceBillingEvent.class,
                  "Billing event",
                  field("Student number", FinanceBillingEvent::getStudentNumber),
                  field("Status", FinanceBillingEvent::getStatus),
                  field("Description", FinanceBillingEvent::getDescription),
                  field("Event number", FinanceBillingEvent::getEventNumber),
                  field("Source service", FinanceBillingEvent::getSourceService),
                  field("Source event type", FinanceBillingEvent::getSourceEventType),
                  field("Source aggregate type", FinanceBillingEvent::getSourceAggregateType),
                  field("Source line reference", FinanceBillingEvent::getSourceLineReference),
                  field("Quantity", FinanceBillingEvent::getQuantity),
                  field(
                      "Transaction currency code",
                      FinanceBillingEvent::getTransactionCurrencyCode))),
          Map.entry(
              "billing-policies",
              CompactRecord.of(
                  FinanceBillingPolicy.class,
                  "Billing policy",
                  field("Name", FinanceBillingPolicy::getName),
                  field("Code", FinanceBillingPolicy::getCode),
                  field("Status", FinanceBillingPolicy::getStatus),
                  field("Policy version", FinanceBillingPolicy::getPolicyVersion),
                  field("Source event type", FinanceBillingPolicy::getSourceEventType),
                  field("Line basis", FinanceBillingPolicy::getLineBasis),
                  field("Quantity basis", FinanceBillingPolicy::getQuantityBasis),
                  field("Fixed quantity", FinanceBillingPolicy::getFixedQuantity),
                  field("Effective from", FinanceBillingPolicy::getEffectiveFrom),
                  field("Effective until", FinanceBillingPolicy::getEffectiveUntil))),
          Map.entry(
              "invoices",
              CompactRecord.of(
                  FinanceInvoice.class,
                  "Invoice",
                  field("Student number", FinanceInvoice::getStudentNumber),
                  field("Invoice number", FinanceInvoice::getInvoiceNumber),
                  field("Status", FinanceInvoice::getStatus),
                  field("Transaction currency code", FinanceInvoice::getTransactionCurrencyCode),
                  field("Base currency code", FinanceInvoice::getBaseCurrencyCode),
                  field("Gross transaction amount", FinanceInvoice::getGrossTransactionAmount),
                  field(
                      "Transaction discount amount", FinanceInvoice::getTransactionDiscountAmount),
                  field("Net transaction amount", FinanceInvoice::getNetTransactionAmount),
                  field("Gross base amount", FinanceInvoice::getGrossBaseAmount),
                  field("Base discount amount", FinanceInvoice::getBaseDiscountAmount))),
          Map.entry(
              "student-payments",
              CompactRecord.of(
                  StudentAccountPayment.class,
                  "Student payment",
                  field("Payment number", StudentAccountPayment::getPaymentNumber),
                  field("Rating status", StudentAccountPayment::getRatingStatus),
                  field("Reconciliation status", StudentAccountPayment::getReconciliationStatus),
                  field(
                      "Transaction currency code",
                      StudentAccountPayment::getTransactionCurrencyCode),
                  field("Transaction amount", StudentAccountPayment::getTransactionAmount),
                  field("Base currency code", StudentAccountPayment::getBaseCurrencyCode),
                  field("Base amount", StudentAccountPayment::getBaseAmount),
                  field("Paid at", StudentAccountPayment::getPaidAt),
                  field("Payer name", StudentAccountPayment::getPayerName),
                  field("Provider code", StudentAccountPayment::getProviderCode))),
          Map.entry(
              "payment-allocations",
              CompactRecord.of(
                  StudentPaymentAllocation.class,
                  "Payment allocation",
                  field("Allocation number", StudentPaymentAllocation::getAllocationNumber),
                  field(
                      "Transaction currency code",
                      StudentPaymentAllocation::getTransactionCurrencyCode),
                  field("Transaction amount", StudentPaymentAllocation::getTransactionAmount),
                  field("Payment base amount", StudentPaymentAllocation::getPaymentBaseAmount),
                  field("Invoice base amount", StudentPaymentAllocation::getInvoiceBaseAmount),
                  field(
                      "Realised exchange difference",
                      StudentPaymentAllocation::getRealisedExchangeDifference),
                  field("Allocated at", StudentPaymentAllocation::getAllocatedAt))),
          Map.entry(
              "exchange-rates",
              CompactRecord.of(
                  ExchangeRate.class,
                  "Exchange rate",
                  field("Rate to base", ExchangeRate::getRateToBase),
                  field("Source currency code", ExchangeRate::getSourceCurrencyCode),
                  field("Status", ExchangeRate::getStatus),
                  field("Base currency code", ExchangeRate::getBaseCurrencyCode),
                  field("Effective from", ExchangeRate::getEffectiveFrom),
                  field("Effective to", ExchangeRate::getEffectiveTo),
                  field("Source name", ExchangeRate::getSourceName),
                  field("Source reference", ExchangeRate::getSourceReference),
                  field("Approved at", ExchangeRate::getApprovedAt),
                  field("Retired at", ExchangeRate::getRetiredAt))),
          Map.entry(
              "payment-receipts",
              CompactRecord.of(
                  StudentPaymentReceipt.class,
                  "Payment receipt",
                  field("Receipt number", StudentPaymentReceipt::getReceiptNumber),
                  field("Issued at", StudentPaymentReceipt::getIssuedAt))),
          Map.entry(
              "credit-notes",
              CompactRecord.of(
                  FinanceCreditNote.class,
                  "Credit note",
                  field("Credit note number", FinanceCreditNote::getCreditNoteNumber),
                  field("Status", FinanceCreditNote::getStatus),
                  field("Transaction currency code", FinanceCreditNote::getTransactionCurrencyCode),
                  field("Transaction amount", FinanceCreditNote::getTransactionAmount),
                  field("Base currency code", FinanceCreditNote::getBaseCurrencyCode),
                  field("Base amount", FinanceCreditNote::getBaseAmount),
                  field("Credit note date", FinanceCreditNote::getCreditNoteDate),
                  field("Prepared at", FinanceCreditNote::getPreparedAt),
                  field("Posted at", FinanceCreditNote::getPostedAt))),
          Map.entry(
              "allocation-reversals",
              CompactRecord.of(
                  StudentPaymentAllocationReversal.class,
                  "Allocation reversal",
                  field("Reversal number", StudentPaymentAllocationReversal::getReversalNumber),
                  field("Reversed at", StudentPaymentAllocationReversal::getReversedAt))),
          Map.entry(
              "payment-reversals",
              CompactRecord.of(
                  StudentPaymentReversal.class,
                  "Payment reversal",
                  field("Reversal number", StudentPaymentReversal::getReversalNumber),
                  field("Reversed at", StudentPaymentReversal::getReversedAt))),
          Map.entry(
              "student-finance-accounts",
              CompactRecord.of(
                  StudentFinanceAccount.class,
                  "Student finance account",
                  field("Student number", StudentFinanceAccount::getStudentNumber),
                  field("Status", StudentFinanceAccount::getStatus),
                  field("Account number", StudentFinanceAccount::getAccountNumber))),
          Map.entry(
              "clearance-policies",
              CompactRecord.of(
                  StudentFinancialClearancePolicy.class,
                  "Financial clearance policy",
                  field("Name", StudentFinancialClearancePolicy::getName),
                  field("Code", StudentFinancialClearancePolicy::getCode),
                  field("Status", StudentFinancialClearancePolicy::getStatus),
                  field(
                      "Maximum outstanding base amount",
                      StudentFinancialClearancePolicy::getMaximumOutstandingBaseAmount),
                  field("Valid from", StudentFinancialClearancePolicy::getValidFrom),
                  field("Valid until", StudentFinancialClearancePolicy::getValidUntil),
                  field("Requested at", StudentFinancialClearancePolicy::getRequestedAt),
                  field("Approved at", StudentFinancialClearancePolicy::getApprovedAt),
                  field("Retired at", StudentFinancialClearancePolicy::getRetiredAt))),
          Map.entry(
              "application-payment-references",
              CompactRecord.of(
                  ApplicationPaymentReference.class,
                  "Application payment reference",
                  field("Status", ApplicationPaymentReference::getStatus),
                  field("Reference", ApplicationPaymentReference::getReference),
                  field("Amount due", ApplicationPaymentReference::getAmountDue),
                  field("Currency code", ApplicationPaymentReference::getCurrencyCode),
                  field("Base currency code", ApplicationPaymentReference::getBaseCurrencyCode),
                  field("Base amount due", ApplicationPaymentReference::getBaseAmountDue),
                  field("Rating status", ApplicationPaymentReference::getRatingStatus),
                  field(
                      "Required for submission",
                      ApplicationPaymentReference::isRequiredForSubmission),
                  field("Expires at", ApplicationPaymentReference::getExpiresAt),
                  field("Paid at", ApplicationPaymentReference::getPaidAt))),
          Map.entry(
              "ecocash-attempts",
              CompactRecord.of(
                  EcoCashAttempt.class,
                  "EcoCash payment attempt",
                  field("Payment reference", EcoCashAttempt::referenceCode),
                  field("State", EcoCashAttempt::state),
                  field("Amount", EcoCashAttempt::amount),
                  field("Currency", EcoCashAttempt::currency))));

  private final EntityManager entityManager;

  private final FinanceFeeRuleRepository feeRules;
  private final GovernedFinanceCollectionsService collections;

  public CompactRegisterController(
      EntityManager entityManager,
      FinanceFeeRuleRepository feeRules,
      GovernedFinanceCollectionsService collections) {
    this.entityManager = entityManager;
    this.feeRules = feeRules;
    this.collections = collections;
  }

  @PreAuthorize("hasAnyAuthority('PERM_FINANCE_FEE_CATALOGUE_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"FINANCE_FEE_CATALOGUE_READ"})
  @GetMapping("/{kind:fee-catalogues|fee-rules}/{id}")
  public CompactRecord.Result readFeeCatalogues(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_FINANCE_FEE_STRUCTURE_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"FINANCE_FEE_STRUCTURE_READ"})
  @GetMapping("/{kind:fee-structures}/{id}")
  public CompactRecord.Result readFeeStructures(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    var result = RECORDS.get(kind).read(entityManager, id, audit);
    if (audit) return result;
    boolean unrated =
        feeRules.findAllByFeeStructureIdAndDeletedAtIsNullOrderByStructureLineNumberAsc(id).stream()
            .anyMatch(rule -> rule.getRatingStatus() == FinanceFeeRule.RatingStatus.UNRATED);
    return result.withActionFacts(Map.of("Has unrated lines", Boolean.toString(unrated)));
  }

  @PreAuthorize("hasAnyAuthority('PERM_FINANCE_STUDENT_DISCOUNT_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"FINANCE_STUDENT_DISCOUNT_READ"})
  @GetMapping("/{kind:student-discount-rules}/{id}")
  public CompactRecord.Result readStudentDiscountRules(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_FINANCE_BILLING_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"FINANCE_BILLING_READ"})
  @GetMapping("/{kind:billing-events|billing-policies|invoices}/{id}")
  public CompactRecord.Result readBillingEvents(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_FINANCE_COLLECTIONS_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"FINANCE_COLLECTIONS_READ"})
  @GetMapping(
      "/{kind:student-payments|payment-allocations|exchange-rates|payment-receipts|credit-notes|allocation-reversals|payment-reversals}/{id}")
  public CompactRecord.Result readStudentPayments(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    var result = RECORDS.get(kind).read(entityManager, id, audit);
    if (audit) return result;
    return switch (kind) {
      case "student-payments" -> result.withActionFacts(collections.paymentActionFacts(id));
      case "payment-allocations" ->
          result.withActionFacts(
              Map.of("Reversed", Boolean.toString(collections.allocationReversed(id))));
      default -> result;
    };
  }

  @PreAuthorize("hasAnyAuthority('PERM_FINANCE_STUDENT_ACCOUNT_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"FINANCE_STUDENT_ACCOUNT_READ"})
  @GetMapping("/{kind:student-finance-accounts}/{id}")
  public CompactRecord.Result readStudentFinanceAccounts(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_FINANCE_CLEARANCE_POLICY_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"FINANCE_CLEARANCE_POLICY_READ"})
  @GetMapping("/{kind:clearance-policies}/{id}")
  public CompactRecord.Result readClearancePolicies(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_FINANCE_APPLICATION_PAYMENT_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"FINANCE_APPLICATION_PAYMENT_READ"})
  @GetMapping("/{kind:application-payment-references|ecocash-attempts}/{id}")
  public CompactRecord.Result readApplicationPaymentReferences(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }
}
