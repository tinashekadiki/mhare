package zw.ac.uz.emhare.finance;

import java.util.*;
import java.util.stream.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;

/**
 * Database projections for independent finance work queues. Each report explicitly lists its public
 * fields. The server owns the column expressions and all search terms are bound.
 *
 * @author Tinashe K
 */
@Component
@Transactional(readOnly = true)
public class FinanceRegisters {
  private final JdbcTemplate jdbc;

  public FinanceRegisters(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public record Page(
      List<Map<String, Object>> items, long totalElements, Map<String, Number> counts) {}

  private record Report(String sql, String keys, String ordering) {}

  private static Report report(String resource) {
    return switch (resource) {
      case "billingEvents" ->
          new Report(
              """
select r.id,r.event_number,r.student_number,r.student_finance_account_id,a.account_number,
r.description,r.source_service,r.source_line_reference,c.code fee_code,l.rule_version fee_rule_version,
r.quantity,r.gross_transaction_amount,r.transaction_discount_amount,r.transaction_currency_code,r.transaction_amount,r.base_amount,r.status,r.effective_at,r.submitted_at,r.version
from finance_billing_events r join student_finance_accounts a on a.id=r.student_finance_account_id
join finance_fee_catalogues c on c.id=r.fee_catalogue_id join finance_fee_rules l on l.id=r.fee_rule_id
where r.deleted_at is null
""",
              "event_number student_number fee_code transaction_amount base_amount status"
                  + " account_number description source_service source_line_reference"
                  + " fee_rule_version quantity transaction_currency_code",
              "submitted_at desc");
      case "billingPolicies" ->
          new Report(
              """
select r.id,r.code,r.name,r.policy_version,r.effective_from,c.code fee_code,r.fixed_quantity,r.line_basis,r.quantity_basis,r.status,r.version
from finance_billing_policies r join finance_fee_catalogues c on c.id=r.fee_catalogue_id where r.deleted_at is null
""",
              "code name policy_version effective_from fee_code status",
              "code,policy_version desc");
      case "invoices" ->
          new Report(
              """
select r.id,r.invoice_number,r.student_number,r.student_finance_account_id,a.account_number,
r.transaction_currency_code,r.gross_transaction_amount,r.gross_base_amount,
r.net_transaction_amount,r.net_base_amount,r.transaction_discount_amount,
r.net_transaction_amount - coalesce(allocated.amount,0) - coalesce(credited.amount,0) outstanding_amount,
r.due_date,r.posted_at,r.status,
(select count(*) from finance_invoice_lines l where l.invoice_id=r.id and l.deleted_at is null) line_count
from finance_invoices r join student_finance_accounts a on a.id=r.student_finance_account_id
left join (
  select x.invoice_id,sum(x.transaction_amount) amount from student_payment_allocations x
  where x.deleted_at is null and not exists (
    select 1 from student_payment_allocation_reversals v where v.allocation_id=x.id and v.deleted_at is null)
  group by x.invoice_id
) allocated on allocated.invoice_id=r.id
left join (
  select invoice_id,sum(transaction_amount) amount from finance_credit_notes
  where status='POSTED' and deleted_at is null group by invoice_id
) credited on credited.invoice_id=r.id
where r.deleted_at is null
""",
              "invoice_number student_number account_number transaction_currency_code"
                  + " gross_transaction_amount gross_base_amount net_transaction_amount net_base_amount outstanding_amount transaction_discount_amount due_date status",
              "posted_at desc");
      case "invoiceLines" ->
          new Report(
              """
select id,invoice_id,line_number,fee_code,description,transaction_currency_code,transaction_amount,base_amount from finance_invoice_lines where deleted_at is null
""",
              "line_number fee_code description transaction_currency_code transaction_amount"
                  + " base_amount",
              "line_number");
      case "applicationPayments" ->
          new Report(
              """
              with attempts as (
                select id, payment_reference_id, 'ECOCASH' provider_code, provider_reference,
                       reference_code, amount, currency, state, created_at, correlator,
                       right(subscriber,4) phone_ending,
                       case when state in ('PENDING','TIMEOUT','RECONCILIATION_REQUIRED') then id end eco_cash_attempt_id
                from ecocash_payment_attempts where deleted_at is null
                union all
                select id, payment_reference_id, provider_code, provider_transaction_reference,
                       merchant_reference, transaction_amount, transaction_currency_code, status,
                       created_at, merchant_trace, null, null
                from application_payment_provider_attempts where deleted_at is null
              ), activity as (
                -- A settled attempt and its Finance payment are one entry. Keep unmatched retries and bank postings.
                select coalesce(p.payment_reference_id,a.payment_reference_id) fee_id,
                       p.id payment_id, a.id attempt_id, a.eco_cash_attempt_id,
                       coalesce(p.provider_code,a.provider_code) provider_code,
                       coalesce(p.provider_transaction_reference,a.provider_reference) provider_reference,
                       coalesce(p.amount,a.amount) amount, coalesce(p.currency_code,a.currency) currency,
                       coalesce(p.status,a.state) status, coalesce(p.created_at,a.created_at) created_at,
                       a.reference_code, a.correlator, a.phone_ending, p.paid_at, p.rating_status, p.base_amount
                from attempts a full join (select * from application_payments where deleted_at is null) p
                  on a.payment_reference_id=p.payment_reference_id and a.provider_code=p.provider_code
                  and a.provider_reference=p.provider_transaction_reference and a.state='CONFIRMED'
              )
              select coalesce(x.payment_id,x.attempt_id,r.id) id,
                     case when x.payment_id is not null then 'Payment'
                          when x.attempt_id is not null then 'Attempt' else 'Reference' end kind,
                     r.reference, r.status fee_status, x.reference_code attempt_reference,
                     coalesce(x.provider_code,'UNASSIGNED') provider_code,
                     case x.provider_code when 'ECOCASH' then 'EcoCash' when 'CBZ_IVERI_LITE' then 'CBZ iVeri'
                          when 'ZIMSWITCH' then 'ZimSwitch' when 'BANK_TRANSFER' then 'Bank transfer'
                          else coalesce(x.provider_code,'Unassigned') end provider,
                     coalesce(x.amount,r.amount_due) amount, coalesce(x.currency,r.currency_code) currency,
                     coalesce(x.status,r.status) status, coalesce(x.created_at,r.created_at) created_at,
                     x.provider_reference, x.correlator, x.phone_ending, x.eco_cash_attempt_id,
                     x.paid_at, receipt.receipt_number, coalesce(x.rating_status,r.rating_status) rating_status,
                     case when x.payment_id is null then r.base_amount_due else x.base_amount end base_amount
              from application_payment_references r left join activity x on x.fee_id=r.id
              left join finance_receipts receipt on receipt.application_payment_id=x.payment_id and receipt.deleted_at is null
              where r.deleted_at is null
              """,
              "reference kind provider provider_code amount currency status fee_status created_at paid_at"
                  + " provider_reference receipt_number attempt_reference correlator phone_ending rating_status base_amount",
              "created_at desc");
      case "payments" ->
          new Report(
              """
select r.id,r.payment_number,r.payer_name,r.provider_code,r.provider_transaction_reference,r.payment_channel,
a.id student_finance_account_id,a.account_number,a.student_number,r.transaction_currency_code,r.transaction_amount,
r.base_amount,r.paid_at,r.rating_status,r.reconciliation_status,r.version,
case when v.id is null and r.reconciliation_status='RECONCILED' and a.id is not null
then r.transaction_amount-coalesce(allocated.amount,0) else 0 end available_amount,
(a.id is null) in_suspense,(v.id is not null) reversed,v.id reversal_id,b.receipt_number,b.id receipt_id
from student_account_payments r
left join student_payment_suspense_resolutions s on s.payment_id=r.id and s.deleted_at is null
left join student_finance_accounts a on a.id=coalesce(r.student_finance_account_id,s.student_finance_account_id)
left join student_payment_reversals v on v.payment_id=r.id and v.deleted_at is null
left join student_payment_receipts b on b.payment_id=r.id and b.deleted_at is null
left join (
  select x.payment_id,sum(x.transaction_amount) amount from student_payment_allocations x
  where x.deleted_at is null and not exists (
    select 1 from student_payment_allocation_reversals v where v.allocation_id=x.id and v.deleted_at is null)
  group by x.payment_id
) allocated on allocated.payment_id=r.id
where r.deleted_at is null
""",
              "payment_number payer_name account_number transaction_amount base_amount available_amount"
                  + " reconciliation_status receipt_number provider_code"
                  + " provider_transaction_reference paid_at rating_status student_number"
                  + " transaction_currency_code",
              "paid_at desc");
      case "exchangeRates" ->
          new Report(
              """
select id,source_currency_code,base_currency_code,rate_to_base,effective_from,effective_to,source_name,source_reference,status,version
from exchange_rates where deleted_at is null
""",
              "source_currency_code source_name rate_to_base effective_from effective_to status"
                  + " source_reference base_currency_code",
              "effective_from desc");
      case "allocations" ->
          new Report(
              """
select r.id,r.allocation_number,r.transaction_currency_code,r.transaction_amount,r.payment_base_amount,
r.invoice_base_amount,r.realised_exchange_difference,r.allocated_at,r.version,p.payment_number,i.invoice_number,
(v.id is not null) reversed,v.id reversal_id,v.reversal_number
from student_payment_allocations r join student_account_payments p on p.id=r.payment_id join finance_invoices i on i.id=r.invoice_id
left join student_payment_allocation_reversals v on v.allocation_id=r.id and v.deleted_at is null where r.deleted_at is null
""",
              "allocation_number payment_number invoice_number transaction_amount allocated_at"
                  + " reversal_number",
              "allocated_at desc");
      case "creditNotes" ->
          new Report(
              """
select r.id,r.credit_note_number,i.invoice_number,r.transaction_currency_code,r.transaction_amount,r.base_amount,
r.credit_note_date,r.status,r.version,r.posted_at,r.prepared_at,
(select count(*) from finance_credit_note_lines l where l.credit_note_id=r.id and l.deleted_at is null) lines
from finance_credit_notes r join finance_invoices i on i.id=r.invoice_id where r.deleted_at is null
""",
              "credit_note_number invoice_number transaction_amount base_amount lines status"
                  + " credit_note_date",
              "prepared_at desc");
      case "catalogues" ->
          new Report(
              """
select id,code,name,description,charge_type,receivable_account_code,revenue_account_code,tax_code,base_currency_code,status,version
from finance_fee_catalogues where deleted_at is null
""",
              "code name charge_type status receivable_account_code revenue_account_code tax_code",
              "code");
      case "applicationOptions" ->
          new Report(
              """
select r.id,r.code,r.name,r.description,r.fee_context,r.scope_type,r.programme_level_id,r.programme_level_code,r.programme_level_name,
r.applicant_category_code,r.transaction_currency_code,r.effective_from,r.effective_until,r.status,r.version,
(select sum(l.transaction_amount) from finance_fee_rules l where l.fee_structure_id=r.id and l.deleted_at is null) total_transaction_amount
from finance_fee_structures r where r.deleted_at is null and r.fee_context='APPLICATION' and r.status<>'RETIRED'
""",
              "code name status programme_level_code programme_level_name applicant_category_code"
                  + " total_transaction_amount transaction_currency_code",
              "code");
      case "structures" ->
          new Report(
              """
select r.id,r.code,r.name,r.fee_context,r.scope_type,r.scope_reference_code,r.scope_reference_name,r.programme_level_code,
r.programme_level_name,r.applicant_category_code,r.transaction_currency_code,r.effective_from,r.effective_until,r.status,r.version,r.created_at,
r.description,r.activated_at,r.activation_reason,r.retired_at,r.retirement_reason,
l.line_count,l.amount,l.unrated,l.receivable_account_code,l.revenue_account_code
from finance_fee_structures r left join lateral (
select count(*) line_count,sum(f.transaction_amount) amount,bool_or(f.rating_status='UNRATED') unrated,
(array_agg(c.receivable_account_code order by f.structure_line_number))[1] receivable_account_code,
(array_agg(c.revenue_account_code order by f.structure_line_number))[1] revenue_account_code
from finance_fee_rules f join finance_fee_catalogues c on c.id=f.fee_catalogue_id
where f.fee_structure_id=r.id and f.deleted_at is null) l on true where r.deleted_at is null
""",
              "code name fee_context status effective_from amount scope_reference_name"
                  + " programme_level_name applicant_category_code transaction_currency_code",
              "created_at desc");
      case "structureLines" ->
          new Report(
              """
select r.id,r.fee_structure_id,r.structure_line_number line_number,r.structure_line_description description,c.code fee_code,c.name fee_name,
c.receivable_account_code,c.revenue_account_code,c.tax_code,r.transaction_currency_code,r.transaction_amount,r.rating_status,r.base_amount,r.base_currency_code
from finance_fee_rules r join finance_fee_catalogues c on c.id=r.fee_catalogue_id where r.deleted_at is null
""",
              "line_number description receivable_account_code transaction_amount fee_code fee_name"
                  + " revenue_account_code tax_code",
              "line_number");
      case "feeLines" ->
          new Report(
              """
select coalesce(l.id,c.id) id,c.id catalogue_id,c.code,c.name,c.charge_type,c.receivable_account_code,c.revenue_account_code,c.tax_code,c.status,c.version,
c.description,c.created_at,c.activated_at,c.activation_reason,c.retired_at,c.retirement_reason,
l.created_at price_created_at,l.approved_at,l.approval_reason,l.retired_at price_retired_at,l.retirement_reason price_retirement_reason,
concat_ws(' ',c.code,c.name,c.charge_type) definition,concat_ws(' ',c.receivable_account_code,c.revenue_account_code,c.tax_code) posting,
l.id rule_id,l.rule_version,l.status rule_status,l.version rule_revision,l.rating_status,l.transaction_currency_code,l.transaction_amount,l.base_currency_code,
l.base_amount,l.effective_from,l.effective_until,coalesce(l.status,c.status) state,
concat_ws(' ',l.rule_version,(select string_agg(concat_ws(' ',s.scope_dimension,s.reference_code,s.reference_name),', ')
from finance_fee_rule_scopes s where s.fee_rule_id=l.id and s.deleted_at is null)) scope,
(select json_agg(json_build_object('scopeDimension',s.scope_dimension,'referenceCode',s.reference_code,'referenceName',s.reference_name) order by s.scope_dimension)::text
from finance_fee_rule_scopes s where s.fee_rule_id=l.id and s.deleted_at is null) scope_details
from finance_fee_catalogues c left join finance_fee_rules l on l.fee_catalogue_id=c.id and l.deleted_at is null where c.deleted_at is null
""",
              "definition posting scope transaction_amount base_amount effective_from state"
                  + " transaction_currency_code",
              "code,rule_version desc");
      case "discounts" ->
          new Report(
              """
select r.id,r.code,r.name,r.created_at,r.activated_at,r.activation_reason,r.retired_at,r.retirement_reason,
r.authority_reference,r.academic_unit_id,r.academic_unit_name,r.academic_unit_code,
r.programme_code,r.programme_id,r.programme_name,r.scope_type,r.programme_level_code,r.programme_level_name,r.programme_study_level,
r.target_type,c.code fee_code,c.name fee_name,r.discount_percentage,r.effective_from,r.effective_until,r.status,r.version,
concat_ws(' ',r.scope_type,r.academic_unit_name,r.academic_unit_code,r.programme_code,r.programme_name) scope,
concat_ws(' ',r.programme_level_code,r.programme_level_name,r.programme_study_level) eligibility
from finance_student_discount_rules r left join finance_fee_catalogues c on c.id=r.fee_catalogue_id where r.deleted_at is null
""",
              "code scope target_type eligibility discount_percentage effective_from status name"
                  + " fee_code fee_name authority_reference",
              "code");
      case "clearancePolicies" ->
          new Report(
              """
select id,code,name,academic_period_id,maximum_outstanding_base_amount,valid_from,valid_until,status
from student_financial_clearance_policies where deleted_at is null
""",
              "code name maximum_outstanding_base_amount valid_from valid_until status",
              "code");
      default -> throw new IllegalArgumentException("Unknown finance register.");
    };
  }

  public Page page(String resource, int page, int size, Map<String, String> parameters) {
    var request = RegisterQuery.page(page, size);
    var report = report(resource);
    var fields = List.of(report.keys().split(" "));
    var query =
        RegisterQuery.sql(
            fields.stream().map(JdbcUtils::convertUnderscoreNameToPropertyName).toList(),
            parameters);
    var columns =
        IntStream.range(0, fields.size())
            .mapToObj(i -> fields.get(i) + " as c" + i)
            .collect(Collectors.joining(","));
    var bindings = new ArrayList<Object>();
    var scope =
        new StringBuilder(
            " from (select source.*,id report_id,"
                + columns
                + " from ("
                + report.sql()
                + ") source) register_rows where true");
    if (parameters.containsKey("id")) {
      scope.append(" and id=?");
      bindings.add(UUID.fromString(parameters.get("id")));
    }
    if (parameters.containsKey("ids")) {
      var ids = parameters.get("ids").split(",");
      if (ids.length > 100) throw new IllegalArgumentException("Select at most 100 IDs.");
      scope.append(" and id in (" + String.join(",", Collections.nCopies(ids.length, "?")) + ")");
      Arrays.stream(ids).map(UUID::fromString).forEach(bindings::add);
    }
    if (resource.equals("structures") && parameters.containsKey("application")) {
      scope.append(
          Boolean.parseBoolean(parameters.get("application"))
              ? " and fee_context='APPLICATION'"
              : " and fee_context<>'APPLICATION'");
    }
    if (resource.equals("invoiceLines") || resource.equals("structureLines")) {
      boolean invoice = resource.equals("invoiceLines");
      String id = parameters.get(invoice ? "invoiceId" : "structureId");
      if (id == null) throw new IllegalArgumentException("Select the parent record.");
      scope.append(invoice ? " and invoice_id=?" : " and fee_structure_id=?");
      bindings.add(UUID.fromString(id));
    }
    var counts =
        parameters.containsKey("lookup") || page != 0
            ? Map.<String, Number>of()
            : counts(resource, scope.toString(), bindings);
    if (parameters.containsKey("status")
        && !parameters.get("status").equals("ALL")
        && !Set.of("invoiceLines", "structureLines", "payments", "allocations")
            .contains(resource)) {
      scope.append(" and status=?");
      bindings.add(parameters.get("status"));
    }
    if (resource.equals("feeLines") && parameters.containsKey("priceStatus")) {
      scope.append(" and rule_status=?");
      bindings.add(parameters.get("priceStatus"));
    }
    if (Set.of("RATED", "UNRATED").contains(parameters.getOrDefault("rating", ""))) {
      String rating = parameters.get("rating");
      if (resource.equals("structures")) {
        scope.append(" and unrated=?");
        bindings.add("UNRATED".equals(rating));
      } else if (resource.equals("feeLines")) {
        scope.append(" and rating_status=?");
        bindings.add(rating);
      }
    }
    if (resource.equals("catalogues")) {
      if (parameters.containsKey("excludeStatus")) {
        scope.append(" and status<>?");
        bindings.add(parameters.get("excludeStatus"));
      }
      if (parameters.containsKey("chargeType")) {
        scope.append(" and charge_type=?");
        bindings.add(parameters.get("chargeType"));
      }
    }
    if (resource.equals("exchangeRates") && parameters.containsKey("sourceCurrencyCode")) {
      scope.append(" and source_currency_code=?");
      bindings.add(parameters.get("sourceCurrencyCode"));
    }
    if (resource.equals("invoices")) {
      if (Boolean.parseBoolean(parameters.get("openOnly")))
        scope.append(" and outstanding_amount>0");
      if (parameters.containsKey("accountId")) {
        scope.append(" and student_finance_account_id=?");
        bindings.add(UUID.fromString(parameters.get("accountId")));
      }
      if (parameters.containsKey("currency")) {
        scope.append(" and transaction_currency_code=?");
        bindings.add(parameters.get("currency"));
      }
    }
    if (resource.equals("allocations") && Boolean.parseBoolean(parameters.get("reversed")))
      scope.append(" and reversed");
    if (resource.equals("applicationPayments")) {
      scope.append(
          switch (parameters.getOrDefault("queue", "ALL")) {
            case "ALL" -> "";
            case "PAYMENTS" -> " and kind='Payment'";
            case "ATTEMPTS" -> " and kind='Attempt'";
            case "RECONCILIATION" -> " and eco_cash_attempt_id is not null";
            default -> throw new IllegalArgumentException("Unknown application payment queue.");
          });
    }
    if (resource.equals("payments")) {
      scope.append(
          switch (parameters.getOrDefault("queue", "ALL")) {
            case "ALL" -> "";
            case "UNRATED" -> " and rating_status='UNRATED'";
            case "PENDING" -> " and rating_status='RATED' and reconciliation_status='PENDING'";
            case "SUSPENSE" -> " and in_suspense and reconciliation_status='RECONCILED'";
            case "RECONCILED" -> " and not reversed and reconciliation_status='RECONCILED'";
            case "REVERSED" -> " and reversed";
            default -> throw new IllegalArgumentException("Unknown payment queue.");
          });
    }
    scope.append(query.where());
    bindings.addAll(query.values());
    long total = jdbc.queryForObject("select count(*)" + scope, Long.class, bindings.toArray());
    String order =
        parameters.containsKey("sort")
            ? query.order()
            : " order by " + report.ordering() + ", report_id";
    bindings.add(size);
    bindings.add(request.getOffset());
    String projection =
        Boolean.parseBoolean(parameters.get("lookup"))
            ? switch (resource) {
              case "invoices" ->
                  "id,invoice_number,student_number,transaction_currency_code,gross_transaction_amount,net_transaction_amount,outstanding_amount";
              case "invoiceLines" ->
                  "id,line_number,fee_code,transaction_currency_code,transaction_amount";
              case "exchangeRates" ->
                  "id,source_currency_code,base_currency_code,rate_to_base,effective_from,effective_to";
              case "catalogues" ->
                  "id,code,name,charge_type,description,receivable_account_code,revenue_account_code,tax_code";
              default -> "*";
            }
            : "*";
    var rows =
        jdbc.query(
            "select " + projection + scope + order + " limit ? offset ?",
            (rs, row) -> {
              var result = new LinkedHashMap<String, Object>();
              var metadata = rs.getMetaData();
              for (int column = 1; column <= metadata.getColumnCount(); column++) {
                String name = metadata.getColumnLabel(column);
                if (name.equals("report_id")) break;
                var value = rs.getObject(column);
                result.put(
                    JdbcUtils.convertUnderscoreNameToPropertyName(name),
                    value instanceof java.sql.Timestamp time ? time.toInstant() : value);
              }
              return (Map<String, Object>) result;
            },
            bindings.toArray());
    return new Page(rows, total, counts);
  }

  private Map<String, Number> counts(String resource, String scope, List<Object> bindings) {
    String select =
        switch (resource) {
          case "payments" ->
              """
count(*) total,count(*) filter(where rating_status='UNRATED') unrated,count(*) filter(where reversed) reversed,
count(*) filter(where reconciliation_status='PENDING' and rating_status='RATED') pending,
count(*) filter(where reconciliation_status='RECONCILED' and in_suspense) suspense,
count(*) filter(where reconciliation_status='RECONCILED' and not reversed) reconciled
""";
          case "billingEvents" ->
              "count(*) total,count(*) filter(where status='APPROVED') approved,count(*)"
                  + " filter(where status='PENDING_APPROVAL') pending,count(*) filter(where"
                  + " status='INVOICED') invoiced";
          case "billingPolicies" -> "count(*) total,count(*) filter(where status='ACTIVE') active";
          case "creditNotes" ->
              "count(*) total,count(*) filter(where status='DRAFT') draft,count(*) filter(where"
                  + " status='POSTED') posted,coalesce(sum(base_amount) filter(where"
                  + " status='POSTED'),0) posted_base";
          case "structures" ->
              "count(*) total,count(*) filter(where status='ACTIVE') active,count(*) filter(where"
                  + " status='DRAFT') draft,count(*) filter(where unrated) unrated";
          case "discounts" ->
              "count(*) total,count(*) filter(where status='ACTIVE') active,count(*) filter(where"
                  + " status='DRAFT') draft,count(*) filter(where scope_type='PROGRAMME')"
                  + " programme";
          case "feeLines" ->
              """
count(distinct catalogue_id) total,count(distinct catalogue_id) filter(where status='ACTIVE') active,
count(distinct catalogue_id) filter(where status='DRAFT') draft,count(*) filter(where rule_status='PENDING_RATE') pending_rate,
count(*) filter(where rule_status='DRAFT') awaiting_approval
""";
          default -> "";
        };
    var counts = new HashMap<String, Number>();
    if (!select.isEmpty())
      jdbc.queryForMap("select " + select + scope, bindings.toArray())
          .forEach(
              (key, value) ->
                  counts.put(JdbcUtils.convertUnderscoreNameToPropertyName(key), (Number) value));
    return counts;
  }
}
