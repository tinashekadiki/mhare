// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { ref, computed, watch, defineComponent } from "vue";
import { beforeEach, vi, it, expect } from "vitest";
import EmhareEcoCashPayment from "../../components/domain/finance/EmhareEcoCashPayment.vue";
const confirmAction = vi.fn(),
  request = vi.fn(),
  showError = vi.fn();
Object.assign(globalThis, { ref, computed, watch });
vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: String }));
vi.stubGlobal("useEmhareConfirm", () => ({ showError, confirmAction }));
function render(
  state: null | "PENDING" | "FAILED" | "RECONCILIATION_REQUIRED" | "CONFIRMED" = null,
  available = true,
) {
  return mount(EmhareEcoCashPayment, {
    props: {
      applicationId: "case",
      amountLabel: "USD 20",
      initialStatus: { state, available, phoneEnding: "4567" },
    },
    global: {
      stubs: {
        UButton: {
          props: ["label", "disabled", "type"],
          template: '<button :type="type" :disabled="disabled">{{label}}</button>',
        },
        EmhareFormField: defineComponent({
          props: ["modelValue"],
          emits: ["update:modelValue"],
          template:
            '<input :value="modelValue" @input="$emit(\'update:modelValue\',$event.target.value)">',
        }),
      },
    },
  });
}
beforeEach(() => {
  request.mockReset();
  confirmAction.mockReset();
  showError.mockClear();
});
it("blocks invalid numbers, landlines and foreign numbers before charging", async () => {
  const page = render();
  for (const value of ["123", "0242303211", "+27821234567"]) {
    await page.get("input").setValue(value);
    expect(page.get("button").attributes("disabled")).toBeDefined();
    await page.get("form").trigger("submit");
    expect(request).not.toHaveBeenCalled();
  }
  page.unmount();
});
it("preserves the request after a lost response and polls without resending the charge", async () => {
  const page = render();
  await page.get("input").setValue("0771234567");
  request
    .mockRejectedValueOnce(Error("Timeout"))
    .mockResolvedValueOnce({ available: true, state: "PENDING", phoneEnding: "4567" })
    .mockResolvedValueOnce({ available: false, state: "CONFIRMED", phoneEnding: "4567" });
  await page.get("form").trigger("submit");
  await flushPromises();
  expect(showError).toHaveBeenCalled();
  await page.get("form").trigger("submit");
  await flushPromises();
  expect(request.mock.calls[0]).toEqual(request.mock.calls[1]);
  expect(page.text()).toContain("4567");
  expect(page.find("form").exists()).toBe(false);
  await page.get("button").trigger("click");
  await flushPromises();
  expect(request).toHaveBeenLastCalledWith(
    "/api/finance/application-payment-references/by-application/case/ecocash/check",
    { method: "POST" },
  );
  expect(page.emitted("confirmed")).toHaveLength(1);
});
it("offers another deliberate payment only after a definitive failure", async () => {
  const page = render();
  await page.get("input").setValue("0771234567");
  request.mockResolvedValue({ available: true, state: "FAILED" });
  await page.get("form").trigger("submit");
  await flushPromises();
  expect(page.text()).toContain("declined");
  await page.get("form").trigger("submit");
  await flushPromises();
  expect(request.mock.calls[0]?.[1].body.requestId).not.toBe(
    request.mock.calls[1]?.[1].body.requestId,
  );
  await page.setProps({
    initialStatus: { available: false, state: "RECONCILIATION_REQUIRED", phoneEnding: "4567" },
  });
  expect(page.text()).toContain("Finance needs to reconcile");
  expect(page.find("form").exists()).toBe(false);
});
it("hides the debit action when the channel is disabled or payment already confirmed", () => {
  expect(render(null, false).find("form").exists()).toBe(false);
  expect(render("CONFIRMED").find("button").exists()).toBe(false);
});
it("closes an obsolete wallet prompt after payment by another method", async () => {
  const page = render("PENDING");
  request.mockResolvedValueOnce({ available: false, state: "PAID_ELSEWHERE", phoneEnding: "4567" });
  await page.get("button").trigger("click");
  await flushPromises();
  expect(page.text()).toContain("paid by another method");
  expect(page.text()).not.toContain("Approve the payment");
  expect(page.find("button").exists()).toBe(false);
  expect(page.emitted("confirmed")).toHaveLength(1);
});

it("checks in the background through the 5, 60 and 5 second phases without a second charge", async () => {
  vi.useFakeTimers();
  const page = render();
  try {
    const pending = {
      available: true,
      state: "PENDING",
      phoneEnding: "4567",
      attemptId: "first",
      remainingMillis: 70000,
    };
    request.mockResolvedValue(pending);
    await page.get("input").setValue("0771234567");
    await page.get("form").trigger("submit");
    await vi.advanceTimersByTimeAsync(4999);
    expect(page.text()).toContain("Checking EcoCash");
    expect(request.mock.calls.length).toBeGreaterThan(1);
    await vi.advanceTimersByTimeAsync(1);
    expect(page.get('[role="timer"]').text()).toContain("60");
    await vi.advanceTimersByTimeAsync(59000);
    expect(page.get('[role="timer"]').text()).toMatch(/1/);
    await vi.advanceTimersByTimeAsync(1000);
    expect(page.text()).toContain("Final check");
    await vi.advanceTimersByTimeAsync(4999);
    expect(page.text()).not.toContain("TIMEOUT");
    await vi.advanceTimersByTimeAsync(1);
    expect(page.text()).toContain("TIMEOUT");
    const total = request.mock.calls.length;
    await vi.advanceTimersByTimeAsync(15000);
    expect(request).toHaveBeenCalledTimes(total);
    expect(request.mock.calls.filter(([url]) => !url.endsWith("/check"))).toHaveLength(1);
  } finally {
    page.unmount();
    vi.useRealTimers();
  }
});

it("restores remaining time, tolerates unavailable checks and asks before a targeted retry", async () => {
  vi.useFakeTimers();
  const page = render();
  try {
    const old = {
      available: true,
      state: "PENDING" as const,
      phoneEnding: "4567",
      attemptId: "old",
      remainingMillis: 8000,
    };
    request.mockRejectedValueOnce(Error("Network unavailable")).mockResolvedValue(old);
    await page.setProps({ initialStatus: old });
    expect(page.get('[role="timer"]').text()).toBe("3s");
    await vi.advanceTimersByTimeAsync(8000);
    expect(showError).not.toHaveBeenCalled();
    expect(page.text()).toContain("TIMEOUT");
    await page.get("button").trigger("click");
    await vi.advanceTimersByTimeAsync(1);
    expect(page.text()).toContain("TIMEOUT");
    await page.get("input").setValue("0771234567");
    confirmAction.mockResolvedValueOnce(false).mockResolvedValueOnce(true);
    await page.get("form").trigger("submit");
    await vi.advanceTimersByTimeAsync(1);
    expect(confirmAction).toHaveBeenCalledWith(
      expect.objectContaining({ text: expect.stringContaining("charged twice") }),
    );
    expect(request.mock.calls.every(([url]) => url.endsWith("/check"))).toBe(true);
    request.mockResolvedValue({ ...old, attemptId: "new", remainingMillis: 69900 });
    await page.get("form").trigger("submit");
    await vi.advanceTimersByTimeAsync(1);
    expect(request.mock.calls.at(-1)?.[1].body).toMatchObject({
      retryOf: "old",
      mobileNumber: "+263771234567",
    });
    expect(page.text()).toContain("Checking EcoCash");
  } finally {
    page.unmount();
    vi.useRealTimers();
  }
});

it("stops on confirmation during the countdown", async () => {
  vi.useFakeTimers();
  const page = render("PENDING");
  try {
    request
      .mockResolvedValueOnce({ available: true, state: "PENDING", remainingMillis: 68000 })
      .mockResolvedValue({ available: false, state: "CONFIRMED" });
    await vi.advanceTimersByTimeAsync(80000);
    expect(request).toHaveBeenCalledTimes(2);
    expect(page.text()).toContain("Finance has confirmed");
    expect(page.emitted("confirmed")).toHaveLength(1);
  } finally {
    page.unmount();
    vi.useRealTimers();
  }
});

it("does not overlap slow checks or process a late response after unmount", async () => {
  vi.useFakeTimers();
  const page = render("PENDING");
  try {
    let complete!: (value: unknown) => void;
    request.mockImplementation(
      () =>
        new Promise((resolve) => {
          complete = resolve;
        }),
    );
    await vi.advanceTimersByTimeAsync(70000);
    expect(request).toHaveBeenCalledTimes(1);
    expect(page.text()).toContain("TIMEOUT");
    await page.get("button").trigger("click");
    page.unmount();
    complete({ state: "CONFIRMED" });
    await vi.advanceTimersByTimeAsync(1);
    expect(page.emitted("confirmed")).toBeUndefined();
  } finally {
    vi.useRealTimers();
  }
});
