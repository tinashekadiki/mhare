// Author: Tinashe K
import { flushPromises, mount } from "@vue/test-utils";
import { it, expect, vi, afterEach } from "vitest";
import {
  operationalContext,
  operationalStubs,
  interactiveTableStubs,
  clickButton,
} from "../../../../tests/unit/support/operational-page";
import Defaults from "../../pages/operations/finance-defaults.vue";
afterEach(() => vi.unstubAllGlobals());
async function renderDefaults() {
  const page = mount(Defaults, {
    global: {
      stubs: {
        ...operationalStubs,
        ...interactiveTableStubs,
        UTooltip: { template: "<span><slot/></span>" },
        EmhareCompactRecordLink: { inheritAttrs: false, template: "<slot/>" },
        UPopover: { inheritAttrs: false, template: "<slot/><slot name='content'/>" },
        EmharePaymentMethodLogo: true,
      },
    },
  });
  await flushPromises();
  return page;
}
const blank = {
  currencies: [],
  supportedCurrencies: [],
  logoDocumentId: null,
  configuredKeys: [],
  environmentReady: false,
};
const settings = {
  id: "defaults",
  active: [],
  configured: ["ECOCASH"],
  available: ["ECOCASH"],
  version: 1,
  credentialsWritable: true,
  methods: {
    IVERI: blank,
    ZIMSWITCH: blank,
    ECOCASH: {
      ...blank,
      supportedCurrencies: ["USD", "ZWG"],
      currencies: ["USD"],
      configuredKeys: ["password"],
      environmentReady: true,
    },
  },
};
it("blocks missing providers, selects configured methods and saves a versioned selection", async () => {
  const ctx = operationalContext();
  ctx.request
    .mockResolvedValueOnce(settings)
    .mockResolvedValueOnce({ ...settings, active: ["ECOCASH"], version: 2 });
  const page = await renderDefaults();
  expect(page.findAll("tbody input:disabled")).toHaveLength(2);
  await clickButton(page, "Select ready methods");
  await clickButton(page, "Save defaults");
  await flushPromises();
  expect(ctx.request).toHaveBeenLastCalledWith("/api/finance/defaults/payment-methods", {
    method: "PUT",
    body: { active: ["ECOCASH"], version: 1 },
  });
  expect(ctx.notify).toHaveBeenCalledOnce();
});
it("retains edits after a concurrent change", async () => {
  const ctx = operationalContext();
  ctx.request
    .mockRejectedValueOnce(new Error("Unavailable"))
    .mockResolvedValueOnce(settings)
    .mockRejectedValueOnce(new Error("Stale"));
  const page = await renderDefaults();
  expect(page.text()).toContain("Unavailable");
  await clickButton(page, "Refresh");
  await page.get('input[aria-label="EcoCash"]').setValue(true);
  await clickButton(page, "Save defaults");
  await flushPromises();
  expect(ctx.showError).toHaveBeenCalledOnce();
});
it("retains untouched keys and saves a currency selection and logo with the method", async () => {
  const ctx = operationalContext();
  ctx.request
    .mockResolvedValueOnce(settings)
    .mockResolvedValueOnce({ id: "new-logo" })
    .mockResolvedValueOnce(settings);
  const page = await renderDefaults();
  await clickButton(page, "Configure", 1);
  expect(page.text()).toContain("EcoCash uses ZiG for ZWG payments.");
  const secret = page.get('input[name="password"]');
  expect(secret.attributes("type")).toBe("password");
  expect((secret.element as HTMLInputElement).value).toBe("");
  await page.get('input[name="merchantPin"]').setValue("fixture-pin");
  await page.get('input[value="ZWG"]').setValue(true);
  vi.stubGlobal("URL", { createObjectURL: vi.fn(() => "blob:preview"), revokeObjectURL: vi.fn() });
  const upload = page.get('input[type="file"]');
  Object.defineProperty(upload.element, "files", {
    value: [new File(["png"], "image.png", { type: "image/png" })],
  });
  await upload.trigger("change");
  await page.get("#payment-method-form").trigger("submit");
  await flushPromises();
  expect(ctx.request).toHaveBeenCalledWith("/api/documents/uploads", {
    method: "POST",
    body: expect.any(FormData),
  });
  expect(ctx.request).toHaveBeenCalledWith("/api/finance/defaults/payment-methods/ECOCASH", {
    method: "PUT",
    body: {
      currencies: ["USD", "ZWG"],
      version: 1,
      logoDocumentId: "new-logo",
      credentials: { merchantPin: "fixture-pin" },
    },
  });
  expect(page.text()).not.toContain("fixture-pin");
});
it("protects ZimSwitch activation and protects credentials without a key store", async () => {
  const ctx = operationalContext();
  ctx.request.mockResolvedValueOnce({ ...settings, credentialsWritable: false });
  const page = await renderDefaults();
  await clickButton(page, "Configure", 2);
  expect(page.get('input[name="accessToken"]').attributes("disabled")).toBeDefined();
  await clickButton(page, "Cancel");
  await clickButton(page, "Configure", 0);
  expect(page.get('input[name="applicationId"]').attributes("disabled")).toBeDefined();
  await clickButton(page, "Cancel");
});
it("rejects unsupported logo files and keeps the editor open on failure", async () => {
  const ctx = operationalContext();
  ctx.request.mockResolvedValueOnce(settings).mockRejectedValueOnce(new Error("Conflict"));
  const page = await renderDefaults();
  await clickButton(page, "Configure", 1);
  vi.stubGlobal("URL", { createObjectURL: vi.fn(() => "blob:preview"), revokeObjectURL: vi.fn() });
  const upload = page.get('input[type="file"]');
  Object.defineProperty(upload.element, "files", {
    value: [new File(["x"], "image.pdf", { type: "application/pdf" })],
  });
  await upload.trigger("change");
  expect(ctx.showError).toHaveBeenCalledOnce();
  await page.get('input[value="USD"]').setValue(false);
  await page.get("#payment-method-form").trigger("submit");
  await flushPromises();
  expect(ctx.showError).toHaveBeenCalledTimes(2);
  expect(page.text()).toContain("Cancel");
});

it("edits a secure connection, masks stored fields and submits only replacements", async () => {
  const ctx = operationalContext();
  const connection = {
    enabled: "true",
    gatewayUrl: "https://eu-test.oppwa.com",
    brands: "",
    testMode: "INTERNAL",
  };
  const methods = {
    ...settings.methods,
    ZIMSWITCH: {
      ...blank,
      supportedCurrencies: ["USD", "ZWG"],
      connection,
      configuredKeys: ["accessToken"],
    },
  };
  ctx.request.mockResolvedValue({ ...settings, methods });
  const page = await renderDefaults();
  await clickButton(page, "Configure", 2);
  expect(page.get('input[name="accessToken"]').attributes("placeholder")).toContain("••••");
  expect(page.get('input[name="entityId"]').attributes("type")).toBe("password");
  await page.get('input[name="entityId"]').setValue("only-new");
  await page.get('input[name="brands"]').setValue("BRAND");
  await page.get('input[value="USD"]').setValue(true);
  await page.get('select[name="testMode"]').setValue("EXTERNAL");
  await page.get('input[name="enabled"]').setValue(false);
  await page.get("#payment-method-form").trigger("submit");
  await flushPromises();
  expect(ctx.request).toHaveBeenLastCalledWith("/api/finance/defaults/payment-methods/ZIMSWITCH", {
    method: "PUT",
    body: {
      version: 1,
      currencies: ["USD"],
      logoDocumentId: null,
      credentials: { entityId: "only-new" },
      connection: { ...connection, enabled: "false", brands: "BRAND", testMode: "EXTERNAL" },
    },
  });
  expect(page.text()).not.toContain("only-new");
});

it("identifies a denied logo upload separately and keeps credentials out of the error", async () => {
  const ctx = operationalContext();
  const methods = {
    ...settings.methods,
    IVERI: {
      ...blank,
      supportedCurrencies: ["USD", "ZWG"],
      currencies: ["USD"],
      connection: {
        enabled: "true",
        gatewayUrl: "https://portal.host.iveri.com/Lite/Authorise.aspx",
      },
    },
  };
  ctx.request
    .mockResolvedValueOnce({ ...settings, methods })
    .mockRejectedValueOnce(new Error("Denied"));
  const page = await renderDefaults();
  await clickButton(page, "Configure", 0);
  await page
    .get('select[name="gatewayUrl"]')
    .setValue("https://portal.nedsecure.co.za/Lite/Authorise.aspx");
  await page.get('input[value="ZWG"]').setValue(true);
  expect((page.get('input[value="USD"]').element as HTMLInputElement).checked).toBe(true);
  expect(page.get('input[value="ZWG"]').attributes("disabled")).toBeUndefined();
  vi.stubGlobal("URL", { createObjectURL: vi.fn(() => "blob:preview"), revokeObjectURL: vi.fn() });
  const file = page.get('input[type="file"]');
  Object.defineProperty(file.element, "files", {
    value: [new File(["png"], "badge.png", { type: "image/png" })],
  });
  await file.trigger("change");
  await page.get("#payment-method-form").trigger("submit");
  await flushPromises();
  expect(ctx.showError).toHaveBeenCalledWith("Logo could not be uploaded", expect.any(String));
});

it("keeps actions and applicant selection with their method through column changes, sorting and filtering", async () => {
  const ctx = operationalContext();
  ctx.request.mockResolvedValue(settings);
  const page = await renderDefaults();
  expect(page.get("thead").text()).toContain("Actions");
  expect(page.get("thead").text()).not.toContain("Supported currencies");
  await page.get('input[aria-label="Supported currencies"]').setValue(true);
  await page.get('input[aria-label="Payment type"]').setValue(false);
  expect(page.get("thead").text()).not.toContain("Payment type");
  expect(page.get("thead").text()).toContain("Supported currencies");
  await page.get('[aria-label="Sort by Payment method"]').trigger("click");
  expect(page.get("tbody tr").text()).toContain("EcoCash");
  expect(page.get("tbody tr").text()).toContain("USD · ZWG");
  await page.get('[aria-label="Filter Payment method"]').trigger("click");
  await page.get('input[aria-label="Filter Payment method"]').setValue("cash");
  expect(page.findAll("tbody tr")).toHaveLength(1);
  await page.get('input[aria-label="EcoCash"]').setValue(true);
  expect(page.get('[aria-label="Configure EcoCash"]').attributes("disabled")).toBeDefined();
  await page.get('[aria-label="View EcoCash"]').trigger("click");
  const view = page.get('[role="dialog"]');
  expect(view.text()).toContain("EcoCash");
  expect(view.text()).toContain("API password");
  expect(view.text()).toContain("Stored");
  expect(view.find("input, select, form").exists()).toBe(false);
  await clickButton(page, "Close");
  expect(page.find('[role="dialog"]').exists()).toBe(false);
  expect((page.get('input[aria-label="EcoCash"]').element as HTMLInputElement).checked).toBe(true);
  expect(ctx.request).toHaveBeenCalledTimes(1);
});

it("shows saved visibility, logo and approved connection details without revealing credentials", async () => {
  const ctx = operationalContext();
  ctx.request.mockResolvedValue({
    ...settings,
    active: ["ECOCASH"],
    methods: {
      ...settings.methods,
      ECOCASH: {
        ...settings.methods.ECOCASH,
        logoDocumentId: "logo",
        connection: {
          enabled: "true",
          baseUrl: "https://example.test/payment",
          password: "must-never-render",
        },
      },
      IVERI: { ...blank, supportedCurrencies: ["USD"], connection: { enabled: "false" } },
    },
  });
  const page = await renderDefaults();
  expect(page.get("tbody").text()).toContain("Setup incomplete");
  expect(page.get("tbody").text()).toContain("Unavailable");
  await page.get('input[aria-label="Connector"]').setValue(true);
  expect(page.get("tbody").text()).toContain("Disabled");
  await page.get('[aria-label="View EcoCash"]').trigger("click");
  const view = page.get('[role="dialog"]');
  expect(view.text()).toContain("Enabled");
  expect(view.text()).toContain("https://example.test/payment");
  expect(view.text()).toContain("Yes");
  expect(page.html()).not.toContain("must-never-render");
  await clickButton(page, "Close");
  await page.get('[aria-label="Configure EcoCash"]').trigger("click");
  expect(page.text()).toContain("Replace logo");
  await page
    .get('select[name="baseUrl"]')
    .setValue("https://developers.ecocash.co.zw/sandbox/payment/v1");
  await clickButton(page, "Cancel");
  expect(ctx.request).toHaveBeenCalledOnce();
});

it("only permits activation after a successful test of the saved version and revokes on failure", async () => {
  const ctx = operationalContext();
  const untested = { ...settings, available: [] };
  ctx.request
    .mockResolvedValueOnce(untested)
    .mockResolvedValueOnce({ ...settings, version: 2 })
    .mockResolvedValueOnce({ ...untested, version: 3 })
    .mockRejectedValueOnce(new Error("Unavailable"))
    .mockResolvedValueOnce(untested);
  const page = await renderDefaults();
  const checkbox = () => page.get('input[aria-label="EcoCash"]');
  const probe = () => page.get('[aria-label="Test connection for EcoCash"]');
  expect(page.findAll('[aria-label^="Test connection for "]')).toHaveLength(3);
  expect(
    page.get('[aria-label="Test connection for ZimSwitch"]').attributes("disabled"),
  ).toBeDefined();
  expect(page.text()).toContain("Test required");
  expect(checkbox().attributes("disabled")).toBeDefined();
  await probe().trigger("click");
  await flushPromises();
  expect(ctx.request).toHaveBeenLastCalledWith(
    "/api/finance/defaults/payment-methods/ECOCASH/test-connection",
    { method: "POST", body: { version: 1 } },
  );
  expect(checkbox().attributes("disabled")).toBeUndefined();
  expect((checkbox().element as HTMLInputElement).checked).toBe(false);
  await checkbox().setValue(true);
  expect(probe().attributes("disabled")).toBeDefined();
  await checkbox().setValue(false);
  await probe().trigger("click");
  await flushPromises();
  expect(checkbox().attributes("disabled")).toBeDefined();
  expect(ctx.showError).toHaveBeenCalledOnce();
  await probe().trigger("click");
  await flushPromises();
  expect(ctx.showError).toHaveBeenCalledTimes(2);
  expect(checkbox().attributes("disabled")).toBeDefined();
});

it("shows the shared audience and the sanitised result of each status enquiry", async () => {
  const ctx = operationalContext();
  const result = {
    operation: "GET /v1/query",
    passed: false,
    httpStatus: 403,
    response: "Gateway denied access.",
  };
  ctx.request
    .mockResolvedValueOnce(settings)
    .mockResolvedValueOnce({ ...settings, available: [], testResult: result })
    .mockResolvedValueOnce({
      ...settings,
      available: [],
      testResult: { ...result, httpStatus: null, response: "Gateway timed out." },
    })
    .mockResolvedValueOnce({
      ...settings,
      testResult: {
        ...result,
        passed: true,
        httpStatus: 404,
        response: "No transaction found, as expected.",
      },
    });
  const page = await renderDefaults();
  expect(
    page.get('[aria-label="About payment methods"]').element.parentElement?.getAttribute("text"),
  ).toContain("applicants and students");
  await page.get('[aria-label="About payment methods"]').trigger("click");
  expect(
    page.get('[aria-label="About payment methods"]').element.parentElement?.getAttribute("open"),
  ).toBe("true");
  for (const expected of ["HTTP 403", "Gateway timed out.", "HTTP 404"]) {
    await page.get('[aria-label="Test connection for EcoCash"]').trigger("click");
    await flushPromises();
    expect(page.text()).toContain("GET /v1/query");
    expect(page.text()).toContain(expected);
  }
  expect(ctx.showError).not.toHaveBeenCalled();
  expect(page.get('[role="status"]').text()).toContain("EcoCash connection successful");
  expect(page.text()).toContain("No transaction found, as expected.");
  expect(page.text()).not.toContain("Gateway denied access.");
  await page.get('[aria-label="Dismiss test result"]').trigger("click");
  expect(page.text()).not.toContain("EcoCash connection successful");
});

it("saves USD and ZWG together for a supported iVeri connector", async () => {
  const ctx = operationalContext();
  const methods = {
    ...settings.methods,
    IVERI: { ...blank, supportedCurrencies: ["USD", "ZWG"], currencies: ["USD"] },
  };
  ctx.request.mockResolvedValue({ ...settings, methods });
  const page = await renderDefaults();
  await page.get('[aria-label="Configure iVeri"]').trigger("click");
  const zwg = page.get('input[value="ZWG"]');
  expect(zwg.attributes("disabled")).toBeUndefined();
  await zwg.setValue(true);
  await page.get("#payment-method-form").trigger("submit");
  await flushPromises();
  expect(ctx.request).toHaveBeenLastCalledWith(
    "/api/finance/defaults/payment-methods/IVERI",
    expect.objectContaining({
      method: "PUT",
      body: expect.objectContaining({ currencies: ["USD", "ZWG"] }),
    }),
  );
});

it("shows saved activation and lets staff discard selections without a request", async () => {
  const ctx = operationalContext();
  ctx.request.mockResolvedValue({ ...settings, active: ["ECOCASH"] });
  const page = await renderDefaults();
  expect(page.text()).toContain("Active");
  const checkbox = page.get('input[aria-label="EcoCash"]');
  await checkbox.setValue(false);
  await clickButton(page, "Undo");
  expect((checkbox.element as HTMLInputElement).checked).toBe(true);
  expect(ctx.request).toHaveBeenCalledOnce();
});
