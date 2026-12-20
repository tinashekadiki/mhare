// Author: Tinashe K
import { mount, flushPromises, type VueWrapper } from "@vue/test-utils";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  operationalContext,
  operationalStubs,
} from "../../../../tests/unit/support/operational-page";
import StudentConversions from "../../pages/operations/student-conversions.vue";

const { fire } = vi.hoisted(() => ({ fire: vi.fn() }));
vi.mock("sweetalert2", () => ({ default: { fire } }));
const record = {
  id: "record",
  studentNumber: "R2401",
  status: "FAILED",
  financeProvisioningStatus: "COMPLETED",
  portalProvisioningStatus: "FAILED",
  studentStatus: "ACTIVE",
  programmeEnrolmentStatus: "ACTIVE",
  failureReason: "Failed",
  retryCount: 0,
};
const page = {
  items: [record],
  totalElements: 65,
  counts: { FAILED: 32, PROVISIONING: 12, COMPLETED: 21 },
};
let wrapper: VueWrapper;
let context: ReturnType<typeof operationalContext>;
let view: Record<string, any>;
beforeEach(async () => {
  context = operationalContext();
  context.request.mockResolvedValue(page);
  wrapper = mount(StudentConversions, {
    global: {
      stubs: {
        ...operationalStubs,
        EmhareReturningStudentReviews: true,
        EmhareCompactRecordLink: { template: "<slot />" },
      },
    },
  });
  view = wrapper.vm as unknown as Record<string, any>;
  await flushPromises();
});
afterEach(() => {
  wrapper?.unmount();
  vi.unstubAllGlobals();
  vi.clearAllMocks();
});
describe("server-backed conversion queue", () => {
  it("uses the complete status summary, sends attention and paging to the server, and reloads after retry", async () => {
    expect(view.totals).toEqual({ total: 65, provisioning: 12, failed: 32, completed: 21 });
    await wrapper.get("select").setValue("ATTENTION");
    await flushPromises();
    expect(context.request).toHaveBeenLastCalledWith(
      "/api/student-records/conversions/register?page=0&size=25&status=FAILED",
    );
    await view.loadPage(1, 25, { search: "R24", sort: "studentNumber" });
    expect(context.request).toHaveBeenLastCalledWith(
      "/api/student-records/conversions/register?page=1&size=25&search=R24&sort=studentNumber&status=FAILED",
    );
    fire.mockResolvedValueOnce({ isConfirmed: true, value: "  corrected  " });
    context.request
      .mockResolvedValueOnce({ ...record, retryCount: 1 })
      .mockResolvedValueOnce({ items: [], counts: {}, totalElements: 0 });
    await view.retryConversion(record);
    expect(context.request).toHaveBeenCalledWith("/api/student-records/conversions/record/retry", {
      method: "POST",
      body: { reason: "corrected" },
    });
    expect(view.totals).toEqual({ total: 0, provisioning: 0, failed: 0, completed: 0 });
    expect(context.notify).toHaveBeenCalled();
  });
  it("discards stale data and failures and exposes the current request failure", async () => {
    let finish!: (value: unknown) => void;
    let fail!: (value: Error) => void;
    context.request
      .mockReturnValueOnce(new Promise((resolve) => (finish = resolve)))
      .mockReturnValueOnce(new Promise((_, reject) => (fail = reject)));
    const older = view.loadConversions();
    const newer = view.loadConversions();
    await view.loadConversions();
    finish({ items: [], totalElements: 0, counts: {} });
    fail(new Error("stale"));
    await Promise.all([older, newer]);
    expect(view.totalElements).toBe(65);
    expect(view.loadError).toBe("");
    context.request.mockRejectedValueOnce(new Error("Unavailable"));
    await view.loadConversions();
    expect(wrapper.text()).toContain("Unavailable");
    expect(view.totalElements).toBe(0);
    expect(view.loading).toBe(false);
  });
});
it("validates retry reasons and reports a rejected retry without changing the register", async () => {
  context.request.mockClear();
  fire
    .mockResolvedValueOnce({ isConfirmed: false })
    .mockResolvedValueOnce({ isConfirmed: true, value: " " })
    .mockResolvedValueOnce({ isConfirmed: true, value: "corrected" });
  await view.retryConversion(record);
  await view.retryConversion(record);
  expect(context.request).not.toHaveBeenCalled();
  const validator = fire.mock.calls[0]![0].inputValidator;
  expect(validator(" ")).toContain("required");
  expect(validator("corrected")).toBeUndefined();
  context.request.mockRejectedValueOnce(new Error("Not eligible"));
  await view.retryConversion(record);
  expect(context.showError).toHaveBeenCalledWith(
    "Provisioning could not be retried",
    "Not eligible",
  );
  expect(view.totalElements).toBe(65);
  expect(view.activeActionId).toBeNull();
});
it("reflects provisioning and completed records after a second retry", async () => {
  const timestamp = "2026-07-06T01:00:00Z";
  const provisioning = {
    ...record,
    status: "PROVISIONING",
    retryCount: 1,
    lastRetryAt: timestamp,
    portalProvisioningStatus: "PENDING",
    failureReason: null,
  };
  const completed = {
    ...record,
    id: "other",
    status: "COMPLETED",
    completedAt: timestamp,
    portalProvisioningStatus: "COMPLETED",
    failureReason: null,
  };
  fire.mockResolvedValueOnce({ isConfirmed: true, value: "retry" });
  context.request
    .mockResolvedValueOnce({ ...record, retryCount: 2 })
    .mockResolvedValueOnce({ ...page, items: [provisioning, completed] });
  await wrapper
    .findAll("button")
    .find((button) => button.text() === "Retry provisioning")!
    .trigger("click");
  await flushPromises();
  expect(context.notify).toHaveBeenCalledWith(
    expect.objectContaining({ description: "R2401 has 2 recorded retry attempts." }),
  );
  expect(wrapper.text()).toContain("1 recorded retry");
  expect(wrapper.text()).toContain("Pending");
  expect(wrapper.text()).not.toContain("Manual intervention required");
});
