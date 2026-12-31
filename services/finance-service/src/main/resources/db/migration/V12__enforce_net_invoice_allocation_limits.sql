-- Author: Tinashe K
-- Apply net receivables to new allocations and final rounding. Historical evidence stays immutable.
CREATE OR REPLACE FUNCTION public.enforce_student_payment_allocation() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
DECLARE payment_status varchar(30);
payment_currency varchar(3);
payment_amount numeric(16,2);
payment_base numeric(16,2);
payment_account uuid;
invoice_currency varchar(3);
invoice_account uuid;
invoice_amount numeric(16,2);
invoice_base numeric(16,2);
payment_allocated numeric(16,2);
payment_base_allocated numeric(16,2);
invoice_allocated numeric(16,2);
invoice_base_allocated numeric(16,2);
invoice_credited numeric(16,2);
invoice_base_credited numeric(16,2);
expected_payment_base numeric(16,2);
expected_invoice_base numeric(16,2);

BEGIN IF TG_OP<>'INSERT' THEN
  RAISE EXCEPTION 'Payment-allocation evidence is immutable;
 use an allocation reversal';
END IF;

SELECT reconciliation_status,transaction_currency_code,transaction_amount,base_amount,coalesce(student_finance_account_id,(SELECT student_finance_account_id
FROM student_payment_suspense_resolutions
WHERE payment_id=NEW.payment_id))
INTO payment_status,payment_currency,payment_amount,payment_base,payment_account
FROM student_account_payments
WHERE id=NEW.payment_id;

SELECT transaction_currency_code,student_finance_account_id,net_transaction_amount,net_base_amount
INTO invoice_currency,invoice_account,invoice_amount,invoice_base
FROM finance_invoices
WHERE id=NEW.invoice_id;

SELECT coalesce(sum(a.transaction_amount),0),coalesce(sum(a.payment_base_amount),0)
INTO payment_allocated,payment_base_allocated
FROM student_payment_allocations a
WHERE a.payment_id=NEW.payment_id AND NOT EXISTS(SELECT 1
FROM student_payment_allocation_reversals r
WHERE r.allocation_id=a.id);

SELECT coalesce(sum(a.transaction_amount),0),coalesce(sum(a.invoice_base_amount),0)
INTO invoice_allocated,invoice_base_allocated
FROM student_payment_allocations a
WHERE a.invoice_id=NEW.invoice_id AND NOT EXISTS(SELECT 1
FROM student_payment_allocation_reversals r
WHERE r.allocation_id=a.id);

SELECT coalesce(sum(c.transaction_amount),0),coalesce(sum(c.base_amount),0)
INTO invoice_credited,invoice_base_credited
FROM finance_credit_notes c
WHERE c.invoice_id=NEW.invoice_id AND c.status='POSTED';

IF NEW.transaction_amount=payment_amount-payment_allocated THEN expected_payment_base=payment_base-payment_base_allocated;
ELSE expected_payment_base=round(NEW.transaction_amount*payment_base/payment_amount,2);
END IF;

IF NEW.transaction_amount=invoice_amount-invoice_allocated-invoice_credited THEN expected_invoice_base=invoice_base-invoice_base_allocated-invoice_base_credited;
ELSE expected_invoice_base=round(NEW.transaction_amount*invoice_base/invoice_amount,2);
END IF;

IF payment_status IS DISTINCT
FROM 'RECONCILED'
  OR payment_account IS NULL
  OR payment_account IS DISTINCT
FROM invoice_account
  OR payment_currency IS DISTINCT
FROM invoice_currency
  OR NEW.transaction_currency_code IS DISTINCT
FROM payment_currency
  OR NEW.base_currency_code IS DISTINCT
FROM 'USD'
  OR EXISTS(SELECT 1
FROM student_payment_reversals
WHERE payment_id=NEW.payment_id)
  OR NEW.transaction_amount>payment_amount-payment_allocated
  OR NEW.payment_base_amount>payment_base-payment_base_allocated
  OR NEW.transaction_amount>invoice_amount-invoice_allocated-invoice_credited
  OR NEW.invoice_base_amount>invoice_base-invoice_base_allocated-invoice_base_credited
  OR NEW.payment_base_amount IS DISTINCT
FROM expected_payment_base
  OR NEW.invoice_base_amount IS DISTINCT
FROM expected_invoice_base
  OR NEW.realised_exchange_difference IS DISTINCT
FROM NEW.payment_base_amount-NEW.invoice_base_amount THEN
  RAISE EXCEPTION 'Payment allocation must match available account, currency, payment basis, invoice basis, and realised exchange difference';
END IF;
RETURN NEW;
END $$;
