package zw.ac.uz.emhare.finance.api.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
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
import zw.ac.uz.emhare.testsupport.registers.CompactRegisterContract;

/**
 * @author Tinashe K
 */
class CompactRegisterContractTest {
  @Test
  void routesKnownRegisterRecordsToTheirServiceProjection() throws Exception {
    EntityManager manager = mock(EntityManager.class);
    CompactRegisterContract.verify(
        new CompactRegisterController(
            manager,
            mock(FinanceFeeRuleRepository.class),
            mock(GovernedFinanceCollectionsService.class)),
        manager,
        "/api/finance/compact-records",
        Map.ofEntries(
            Map.entry("fee-catalogues", FinanceFeeCatalogue.class),
            Map.entry("fee-rules", FinanceFeeRule.class),
            Map.entry("fee-structures", FinanceFeeStructure.class),
            Map.entry("student-discount-rules", FinanceStudentDiscountRule.class),
            Map.entry("billing-events", FinanceBillingEvent.class),
            Map.entry("billing-policies", FinanceBillingPolicy.class),
            Map.entry("invoices", FinanceInvoice.class),
            Map.entry("student-payments", StudentAccountPayment.class),
            Map.entry("payment-allocations", StudentPaymentAllocation.class),
            Map.entry("exchange-rates", ExchangeRate.class),
            Map.entry("payment-receipts", StudentPaymentReceipt.class),
            Map.entry("credit-notes", FinanceCreditNote.class),
            Map.entry("allocation-reversals", StudentPaymentAllocationReversal.class),
            Map.entry("payment-reversals", StudentPaymentReversal.class),
            Map.entry("student-finance-accounts", StudentFinanceAccount.class),
            Map.entry("clearance-policies", StudentFinancialClearancePolicy.class),
            Map.entry("application-payment-references", ApplicationPaymentReference.class),
            Map.entry("ecocash-attempts", EcoCashAttempt.class)));
  }

  @Test
  void returnsActivationReadinessForTheSelectedFeeStructure() {
    UUID id = UUID.randomUUID();
    EntityManager manager = mock(EntityManager.class);
    var feeRules = mock(FinanceFeeRuleRepository.class);
    when(manager.find(FinanceFeeStructure.class, id)).thenReturn(mock(FinanceFeeStructure.class));
    var rated = mock(FinanceFeeRule.class);
    when(rated.getRatingStatus()).thenReturn(FinanceFeeRule.RatingStatus.RATED);
    var unrated = mock(FinanceFeeRule.class);
    when(unrated.getRatingStatus()).thenReturn(FinanceFeeRule.RatingStatus.UNRATED);
    when(feeRules.findAllByFeeStructureIdAndDeletedAtIsNullOrderByStructureLineNumberAsc(id))
        .thenReturn(List.of(rated), List.of(rated, unrated));
    var controller =
        new CompactRegisterController(
            manager, feeRules, mock(GovernedFinanceCollectionsService.class));

    assertEquals(
        Map.of("Has unrated lines", "false"),
        controller.readFeeStructures("fee-structures", id, false).actionFacts());
    assertEquals(
        Map.of("Has unrated lines", "true"),
        controller.readFeeStructures("fee-structures", id, false).actionFacts());
  }
}
