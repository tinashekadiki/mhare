// Author: Tinashe K
export const applicationPaymentPath = "/api/finance/application-payment-references";
export type FeeReference = {
  id: string;
  applicationId: string;
  reference: string;
  status: string;
  amountDue: number;
  baseCurrencyCode: string;
  baseAmountDue: number | null;
  requiredForSubmission: boolean;
  expiresAt: string | null;
  paidAt: string | null;
  currencyCode: string;
  workflowCleared: boolean;
  ratingStatus: string;
};
export type MobileAttempt = {
  id: string;
  reference: string;
  correlator: string;
  providerReference: string | null;
  phoneEnding: string;
  amount: number;
  currency: string;
  state: string;
};

export async function checkEcoCashPayment(
  request: (path: string, options: { method: "POST" }) => Promise<{ state: string }>,
  attemptId: string,
) {
  const { state } = await request(
    `${applicationPaymentPath}/ecocash-reconciliation/${encodeURIComponent(attemptId)}/check`,
    { method: "POST" },
  );
  return state.replaceAll("_", " ").toLowerCase();
}

export type ApplicationPaymentRow = {
  id: string;
  reference: string;
  kind: "Payment" | "Attempt" | "Reference";
  provider: string;
  providerCode: string;
  amount: number;
  currency: string;
  status: string;
  feeStatus: string;
  providerReference: string | null;
  attemptReference: string | null;
  receiptNumber: string | null;
  createdAt: string;
  paidAt: string | null;
  ratingStatus: string;
  baseAmount: number | null;
  correlator: string | null;
  phoneEnding: string | null;
  ecoCashAttemptId: string | null;
};
