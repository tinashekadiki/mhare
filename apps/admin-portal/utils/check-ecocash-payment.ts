// Author: Tinashe K
export async function checkEcoCashPayment(
  request: (path: string, options: { method: "POST" }) => Promise<{ state: string }>,
  attemptId: string,
) {
  const { state } = await request(
    `/api/finance/application-payment-references/ecocash-reconciliation/${encodeURIComponent(attemptId)}/check`,
    { method: "POST" },
  );
  return state.replaceAll("_", " ").toLowerCase();
}
