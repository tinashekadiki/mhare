package zw.ac.uz.emhare.finance.api.controller;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;

/**
 * Dashboard counts use the same permissions and record scopes as each source register.
 *
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/finance")
public class FinanceDashboardController {
  private final JdbcClient database;

  public FinanceDashboardController(JdbcClient database) {
    this.database = database;
  }

  public record FeeCounts(long activeDefinitions, long pricingAttention) {}

  public record BillingCounts(long postedInvoices, long pendingApproval) {}

  public record CollectionCounts(
      long pending, long reconciled, long rejected, long unratedPayments, long draftCreditNotes) {}

  @GetMapping("/fee-catalogues/counts")
  @PreAuthorize("hasAuthority('PERM_FINANCE_FEE_CATALOGUE_READ')")
  @DeclaresPermissions(existingOnly = true, value = "FINANCE_FEE_CATALOGUE_READ")
  public FeeCounts feeCounts() {
    return database
        .sql(
            """
            select
              (select count(*) from finance_fee_catalogues
               where deleted_at is null and status='ACTIVE') as active_definitions,
              (select count(*) from finance_fee_rules r
               join finance_fee_catalogues c on c.id=r.fee_catalogue_id
               where c.deleted_at is null and r.deleted_at is null
                 and r.status in ('DRAFT','PENDING_RATE')) as pricing_attention
            """)
        .query(FeeCounts.class)
        .single();
  }

  @GetMapping("/billing/counts")
  @PreAuthorize("hasAuthority('PERM_FINANCE_BILLING_READ')")
  @DeclaresPermissions(existingOnly = true, value = "FINANCE_BILLING_READ")
  public BillingCounts billingCounts() {
    return database
        .sql(
            """
            select
              (select count(*) from finance_invoices where deleted_at is null) as posted_invoices,
              (select count(*) from finance_billing_events
               where deleted_at is null and status='PENDING_APPROVAL') as pending_approval
            """)
        .query(BillingCounts.class)
        .single();
  }

  @GetMapping("/collections/counts")
  @PreAuthorize("hasAuthority('PERM_FINANCE_COLLECTIONS_READ')")
  @DeclaresPermissions(existingOnly = true, value = "FINANCE_COLLECTIONS_READ")
  public CollectionCounts collectionCounts() {
    return database
        .sql(
            """
select count(*) filter(where reconciliation_status='PENDING') as pending,
       count(*) filter(where reconciliation_status='RECONCILED') as reconciled,
       count(*) filter(where reconciliation_status='REJECTED') as rejected,
       count(*) filter(where rating_status='UNRATED') as unrated_payments,
       (select count(*) from finance_credit_notes
        where deleted_at is null and status='DRAFT') as draft_credit_notes
from student_account_payments p
where p.deleted_at is null and not exists (
  select 1 from student_payment_reversals r where r.payment_id=p.id and r.deleted_at is null
)
""")
        .query(CollectionCounts.class)
        .single();
  }
}
