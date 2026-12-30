// Author: Tinashe K
type Mode = "DEFAULT" | "DISABLED" | "CUSTOM";
type Provider = "LOCAL_LOG" | "DISABLED" | "SMTP" | "SMS_HTTPS";
export interface ChannelSettings {
  channel: "EMAIL" | "SMS";
  mode: Mode;
  provider: Provider;
  endpoint: string | null;
  port: number | null;
  security: "STARTTLS" | "TLS" | null;
  sender: string | null;
  displayName: string | null;
  username: string | null;
  credentialStored: boolean;
  storageReady: boolean;
  version: number;
}

export const providerNames: Record<Provider, string> = {
  DISABLED: "Disabled",
  LOCAL_LOG: "Log only",
  SMTP: "SMTP",
  SMS_HTTPS: "HTTPS gateway",
};
