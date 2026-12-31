package zw.ac.uz.emhare.finance.collections.infrastructure.persistence;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.finance.collections.api.model.FinanceCollectionsApiModels.StatementLine;
import zw.ac.uz.emhare.finance.collections.api.model.FinanceCollectionsApiModels.StudentAccountSummary;
import zw.ac.uz.emhare.finance.student.domain.model.StudentFinanceAccount;

/**
 * Read projections only. The USD balance matches posted statement entries. Reversed payments
 * contribute zero and suspense payments only enter an account after resolution.
 *
 * @author Tinashe K
 */
@Component
@Transactional(readOnly = true)
public class StudentAccountRegister {
  private static final String LEDGER =
      """
with movements(account_id,amount) as (
  select student_finance_account_id,net_base_amount
  from finance_invoices where deleted_at is null
  union all
  select i.student_finance_account_id,-c.base_amount
  from finance_credit_notes c join finance_invoices i on i.id=c.invoice_id
  where c.status='POSTED' and c.deleted_at is null and i.deleted_at is null
  union all
  select coalesce(p.student_finance_account_id,s.student_finance_account_id),-p.base_amount
  from student_account_payments p
  left join student_payment_suspense_resolutions s on s.payment_id=p.id and s.deleted_at is null
  where p.reconciliation_status='RECONCILED' and p.deleted_at is null
    and not exists (select 1 from student_payment_reversals v where v.payment_id=p.id and v.deleted_at is null)
  union all
  select i.student_finance_account_id,x.realised_exchange_difference
  from student_payment_allocations x join finance_invoices i on i.id=x.invoice_id
  where x.deleted_at is null and i.deleted_at is null and x.realised_exchange_difference<>0
    and not exists (select 1 from student_payment_allocation_reversals v where v.allocation_id=x.id and v.deleted_at is null)
), balances as (
  select account_id,sum(amount) as balance from movements group by account_id
), accounts as (
  select a.id as report_id,a.student_id,a.student_number as c0,a.account_number as c1,
         a.primary_email as c2,coalesce(b.balance,0) as c3,a.status as c4
  from student_finance_accounts a left join balances b on b.account_id=a.id
  where a.deleted_at is null
)
""";
  private final JdbcClient database;
  private final RegisterReader reader;

  public StudentAccountRegister(JdbcClient database, RegisterReader reader) {
    this.database = database;
    this.reader = reader;
  }

  public record Page<T>(List<T> items, long totalElements) {}

  public record Choice(UUID id, String code, String name) {}

  public record Totals(
      long active, long debtors, long credits, BigDecimal debit, BigDecimal credit) {}

  public record Statement(
      StudentAccountSummary account,
      List<StatementLine> lines,
      long totalElements,
      ClearanceEvidence latestClearance) {}

  public record ClearanceEvidence(
      boolean cleared,
      String reason,
      BigDecimal outstandingBaseAmount,
      BigDecimal maximumOutstandingBaseAmount,
      java.time.Instant evaluatedAt) {}

  private ClearanceEvidence latestClearance(UUID accountId) {
    return database
        .sql(
            """
        select e.cleared, e.reason, e.outstanding_base_amount, p.maximum_outstanding_base_amount, e.evaluated_at
        from student_financial_clearance_evaluations e
        left join student_financial_clearance_policies p on p.id = e.policy_id
        where e.student_finance_account_id = ? and e.deleted_at is null
        order by e.evaluated_at desc, e.id desc limit 1
        """)
        .param(accountId)
        .query(ClearanceEvidence.class)
        .optional()
        .orElse(null);
  }

  private static final String ACCOUNT_MOVEMENTS =
      """
with payment as (
select p.* from student_account_payments p
left join student_payment_suspense_resolutions s on s.payment_id=p.id and s.deleted_at is null
where p.reconciliation_status='RECONCILED' and p.deleted_at is null and coalesce(p.student_finance_account_id,s.student_finance_account_id)=?
), exchange_movements as (
  select x.id,x.allocation_number,x.allocated_at,x.realised_exchange_difference amount
  from student_payment_allocations x join payment p on p.id=x.payment_id
  where x.deleted_at is null and x.realised_exchange_difference<>0
), entries(report_id,c0,c1,line_type,c2,c3,c4,c5,c6,c7) as (
select id,posted_at,invoice_number,'INVOICE','Posted student invoice',
net_transaction_amount,0,net_base_amount,0,transaction_currency_code
from finance_invoices where student_finance_account_id=? and deleted_at is null
union all
select c.id,c.posted_at,c.credit_note_number,'CREDIT_NOTE','Posted invoice correction',
0,c.transaction_amount,0,c.base_amount,c.transaction_currency_code
from finance_credit_notes c join finance_invoices i on i.id=c.invoice_id
where i.student_finance_account_id=? and c.status='POSTED' and c.deleted_at is null and i.deleted_at is null
union all
select id,reconciled_at,payment_number,'PAYMENT','Reconciled student payment',
0,transaction_amount,0,base_amount,transaction_currency_code from payment
union all
select v.id,v.reversed_at,v.reversal_number,'PAYMENT_REVERSAL','Payment reversal',
p.transaction_amount,0,p.base_amount,0,p.transaction_currency_code
from payment p join student_payment_reversals v on v.payment_id=p.id and v.deleted_at is null
union all
select id,allocated_at,allocation_number,'EXCHANGE_DIFFERENCE','Realised exchange difference',
0,0,greatest(amount,0),greatest(-amount,0),'USD' from exchange_movements
union all
select v.id,v.reversed_at,v.reversal_number,'EXCHANGE_REVERSAL','Exchange difference reversal',
0,0,greatest(-x.amount,0),greatest(x.amount,0),'USD'
from exchange_movements x join student_payment_allocation_reversals v on v.allocation_id=x.id and v.deleted_at is null
), statement_rows as (
select *,sum(c5-c6) over(order by c0,c1,report_id) c8 from entries
)
""";

  public BigDecimal baseBalance(UUID id) {
    return database
        .sql(ACCOUNT_MOVEMENTS + "select coalesce(sum(c5-c6),0) from entries")
        .params(id, id, id)
        .query(BigDecimal.class)
        .single();
  }

  /** Apply search outside the running total so hidden entries still affect the balance. */
  public Statement statement(UUID id, int page, int size, Map<String, String> parameters) {
    var pagination = RegisterQuery.page(page, size);
    var query =
        RegisterQuery.sql(
            List.of(
                "occurredAt",
                "reference",
                "description",
                "transactionDebit",
                "transactionCredit",
                "baseDebit",
                "baseCredit",
                "transactionCurrencyCode",
                "runningBaseBalance"),
            parameters);
    var account =
        database
            .sql(
                ACCOUNT_MOVEMENTS
                    + """
                    select id, account_number, student_id, student_number, primary_email, status,
                    (select coalesce(sum(c5-c6),0) from entries) base_balance
                    from student_finance_accounts where id=? and deleted_at is null
                    """)
            .params(id, id, id, id)
            .query(StudentAccountSummary.class)
            .optional()
            .orElseThrow(
                () -> new IllegalArgumentException("Student finance account was not found."));
    String scope = " from statement_rows where true" + query.where();
    long total =
        database
            .sql(ACCOUNT_MOVEMENTS + "select count(*)" + scope)
            .params(id, id, id)
            .params(query.values())
            .query(Long.class)
            .single();
    var rows =
        database
            .sql(
                ACCOUNT_MOVEMENTS
                    + """
select line_type,c1 as reference,c0 as occurred_at,c2 as description,c7 as transaction_currency_code,
c3 as transaction_debit,c4 as transaction_credit,'USD' as base_currency_code,
c5 as base_debit,c6 as base_credit,c8 as running_base_balance
"""
                    + scope
                    + query.order()
                    + " limit ? offset ?")
            .params(id, id, id)
            .params(query.values())
            .param(size)
            .param(pagination.getOffset())
            .query(StatementLine.class)
            .list();
    return new Statement(account, rows, total, latestClearance(id));
  }

  public long count() {
    return database
        .sql("select count(*) from student_finance_accounts where deleted_at is null")
        .query(Long.class)
        .single();
  }

  public Totals totals() {
    return database
        .sql(
            LEDGER
                + """
select count(*) filter(where c4='ACTIVE') as active, count(*) filter(where c3>0) as debtors,
       count(*) filter(where c3<0) as credits, coalesce(sum(c3) filter(where c3>0),0) as debit,
       coalesce(-sum(c3) filter(where c3<0),0) as credit
from accounts
""")
        .query(Totals.class)
        .single();
  }

  public Page<StudentAccountSummary> accounts(int page, int size, Map<String, String> parameters) {
    var pagination = RegisterQuery.page(page, size);
    var query =
        RegisterQuery.sql(
            List.of("studentNumber", "accountNumber", "primaryEmail", "baseBalance", "status"),
            parameters);
    var scope = " from accounts where true" + query.where();
    long total =
        database
            .sql(LEDGER + "select count(*)" + scope)
            .params(query.values())
            .query(Long.class)
            .single();
    var rows =
        database
            .sql(
                LEDGER
                    + "select report_id as id,c1 as account_number,student_id,c0 as"
                    + " student_number,c2 as primary_email,c4 as status,c3 as base_balance"
                    + scope
                    + query.order()
                    + " limit ? offset ?")
            .params(query.values())
            .param(size)
            .param(pagination.getOffset())
            .query(StudentAccountSummary.class)
            .list();
    return new Page<>(rows, total);
  }

  public Page<Choice> lookup(int page, int size, List<UUID> ids, Map<String, String> parameters) {
    if (ids != null && (ids.isEmpty() || ids.size() > 100))
      throw new IllegalArgumentException("Provide between 1 and 100 account IDs.");
    var rows =
        reader.read(
            StudentFinanceAccount.class,
            "from StudentFinanceAccount r where r.status='ACTIVE'"
                + (ids == null ? "" : " and r.id in :ids"),
            ids == null ? Map.of() : Map.of("ids", ids),
            Map.of(
                "studentNumber",
                List.of("r.studentNumber"),
                "accountNumber",
                List.of("r.accountNumber"),
                "primaryEmail",
                List.of("r.primaryEmail")),
            "r.studentNumber",
            parameters,
            RegisterQuery.page(page, size));
    return new Page<>(
        rows.stream()
            .map(row -> new Choice(row.getId(), row.getStudentNumber(), row.getPrimaryEmail()))
            .toList(),
        rows.getTotalElements());
  }
}
