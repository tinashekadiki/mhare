// Author: Tinashe K
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { flushPromises, mount } from "@vue/test-utils";
import {
  clickButton,
  operationalContext,
  operationalStubs,
} from "../../../../tests/unit/support/operational-page";
import Defaults from "../../pages/operations/notification-defaults.vue";

let api: ReturnType<typeof operationalContext>;
const confirmAction = vi.fn();
const email = {
  channel: "EMAIL",
  provider: "SMTP",
  mode: "DEFAULT",
  credentialStored: false,
  storageReady: true,
  version: -1,
};
const sms = { ...email, channel: "SMS", provider: "DISABLED" };
beforeEach(() => {
  api = operationalContext();
  vi.stubGlobal("useEmhareConfirm", () => ({ confirmAction }));
  confirmAction.mockResolvedValue(true);
  api.request.mockImplementation(async (path: string) => (path.endsWith("EMAIL") ? email : sms));
});
afterEach(() => {
  vi.unstubAllGlobals();
  vi.clearAllMocks();
});
it("keeps the password write-only and tests saved settings", async () => {
  const wrapper = await renderOperationalPage(Defaults);
  expect(api.request).toHaveBeenCalledWith("/api/notifications/defaults/SMS");
  await clickButton(wrapper, "Configure", 0);
  await wrapper.get('[aria-label="Email mode"]').setValue("CUSTOM");
  for (const [name, value] of Object.entries({
    endpoint: "mail.example.test",
    username: "admin",
    credential: "secret",
    sender: "mail@example.test",
    displayName: "University",
  }))
    await wrapper.get("#EMAIL-" + name).setValue(value);
  api.request.mockResolvedValueOnce({
    ...email,
    endpoint: "mail.example.test",
    port: 587,
    mode: "CUSTOM",
    security: "STARTTLS",
    username: "admin",
    credentialStored: true,
    version: 0,
    sender: "mail@example.test",
    displayName: "University",
  });
  await clickButton(wrapper, "Save email defaults");
  expect(api.request).toHaveBeenCalledWith("/api/notifications/defaults/EMAIL", {
    method: "PUT",
    body: expect.objectContaining({
      credential: "secret",
      expectedVersion: -1,
      security: "STARTTLS",
      port: 587,
    }),
  });
  expect((wrapper.get("#EMAIL-credential").element as HTMLInputElement).value).toBe("");
  expect(wrapper.text()).not.toContain("secret");
  api.request.mockResolvedValueOnce({ success: true, message: "SMTP connected" });
  await clickButton(wrapper, "Check SMTP connection");
  expect(wrapper.text()).toContain("SMTP connected");
  expect(api.request).toHaveBeenLastCalledWith("/api/notifications/defaults/EMAIL/test", {
    method: "POST",
    body: { recipient: null, expectedVersion: 0 },
  });
  await wrapper.get("#EMAIL-recipient").setValue("me@example.test");
  api.request.mockResolvedValueOnce({ success: false, message: "Rejected" });
  await clickButton(wrapper, "Send test email");
  expect(wrapper.text()).toContain("Rejected");
});
it("saves an HTTPS gateway, confirms sends and shows errors", async () => {
  const wrapper = await renderOperationalPage(Defaults);
  await clickButton(wrapper, "Configure", 1);
  await wrapper.get('[aria-label="SMS mode"]').setValue("CUSTOM");
  await wrapper.get("#SMS-endpoint").setValue("https://sms.example.test/send");
  await wrapper.get("#SMS-credential").setValue("token");
  await wrapper.get("#SMS-sender").setValue("UZ");
  confirmAction.mockResolvedValueOnce(false);
  await clickButton(wrapper, "Save SMS defaults");
  expect(api.request).toHaveBeenCalledTimes(2);
  api.request.mockRejectedValueOnce(new Error("Invalid gateway"));
  await clickButton(wrapper, "Save SMS defaults");
  expect(wrapper.text()).toContain("Invalid gateway");
  api.request.mockResolvedValueOnce({
    ...sms,
    mode: "CUSTOM",
    provider: "SMS_HTTPS",
    version: 2,
    credentialStored: true,
    endpoint: "https://sms.example.test/send",
    sender: "UZ",
  });
  await clickButton(wrapper, "Save SMS defaults");
  await wrapper.get("#SMS-recipient").setValue("+263770000000");
  confirmAction.mockResolvedValueOnce(false);
  await clickButton(wrapper, "Send test SMS");
  api.request.mockRejectedValueOnce(new Error("Timeout"));
  await clickButton(wrapper, "Send test SMS");
  expect(wrapper.text()).toContain("Timeout");
  expect(api.request).toHaveBeenLastCalledWith("/api/notifications/defaults/SMS/test", {
    method: "POST",
    body: { recipient: "+263770000000", expectedVersion: 2 },
  });
  await wrapper.get('[aria-label="SMS mode"]').setValue("DISABLED");
  api.request.mockResolvedValueOnce({ ...sms, mode: "DISABLED", version: 3 });
  await clickButton(wrapper, "Save SMS defaults");
  expect(wrapper.find("#SMS-credential").exists()).toBe(false);
});
it("handles unavailable configuration and server-only credentials", async () => {
  api.request
    .mockRejectedValueOnce(new Error("Unavailable"))
    .mockResolvedValueOnce({ ...sms, provider: "LOCAL_LOG", storageReady: false });
  const wrapper = await renderOperationalPage(Defaults);
  expect(wrapper.text()).toContain("Unavailable");
  expect(wrapper.text()).toContain("Log only");
  api.request
    .mockResolvedValueOnce(email)
    .mockResolvedValueOnce({ ...sms, provider: "LOCAL_LOG", storageReady: false });
  await clickButton(wrapper, "Refresh");
  await flushPromises();
  await clickButton(wrapper, "Configure", 1);
  await wrapper.get('[aria-label="SMS mode"]').setValue("CUSTOM");
  expect(wrapper.text()).toContain("Credential storage");
});

it("reads one local credential without posting the file or accepting an environment dump", async () => {
  const wrapper = await renderOperationalPage(Defaults);
  await clickButton(wrapper, "Configure", 0);
  await wrapper.get('[aria-label="Email mode"]').setValue("CUSTOM");
  const input = wrapper.get("#EMAIL-import");
  const credential = wrapper.get("#EMAIL-credential").element as HTMLInputElement;
  async function choose(file?: { size: number; text: () => Promise<string> }) {
    Object.defineProperty(input.element, "files", {
      configurable: true,
      value: file ? [file] : [],
    });
    await input.trigger("change");
    await flushPromises();
  }
  await choose();
  await choose({ size: 7, text: async () => "sample\n" });
  expect(credential.value).toBe("sample");
  for (const text of ["SMTP_PASSWORD=sample\nSMTP_USERNAME=name", "", "a".repeat(2049)]) {
    await choose({ size: text.length, text: async () => text });
    expect(wrapper.text()).toContain("one credential");
  }
  await choose({
    size: 1,
    text: async () => {
      throw new Error("Read error");
    },
  });
  expect(credential.value).toBe("");
  expect(api.request).toHaveBeenCalledTimes(2);
});

async function renderOperationalPage(page: typeof Defaults) {
  const wrapper = mount(page, {
    global: { stubs: { ...operationalStubs, UTooltip: { template: "<span><slot/></span>" } } },
  });
  await flushPromises();
  return wrapper;
}
it("lists both channels, opens read-only details and tests saved settings from row actions", async () => {
  const wrapper = await renderOperationalPage(Defaults);
  expect(wrapper.findAll("tbody tr")).toHaveLength(2);
  expect(wrapper.find("input").exists()).toBe(false);
  await clickButton(wrapper, "View", 0);
  expect(wrapper.get("[role=dialog]").text()).toContain("Deployment default");
  await clickButton(wrapper, "Close");
  await clickButton(wrapper, "Test", 0);
  expect(wrapper.get("[role=dialog]").text()).toContain("Check SMTP connection");
  expect(wrapper.find("select").exists()).toBe(false);
  await clickButton(wrapper, "Close");
  await clickButton(wrapper, "Refresh");
  expect(api.request).toHaveBeenCalledTimes(4);
});
