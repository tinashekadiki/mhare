// Author: Tinashe K
export const applicationPaymentPath = "/api/finance/application-payment-references";
export type FeeReference = {
  id: string;
  applicationId: string;
  reference: string;
  status: string;
  amountDue: number;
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
