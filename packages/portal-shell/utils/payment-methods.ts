// Author: Tinashe K
export const paymentMethodNames = {
  IVERI: "iVeri",
  ECOCASH: "EcoCash",
  ZIMSWITCH: "ZimSwitch",
} as const;
export type PaymentMethodCode = keyof typeof paymentMethodNames;
