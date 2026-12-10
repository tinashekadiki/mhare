// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { ref, computed } from "vue";
import { beforeEach, describe, expect, it, vi } from "vitest";
import Swal from "sweetalert2";
import EmhareApplicationWithdrawal from "../../components/domain/admissions/EmhareApplicationWithdrawal.vue";
import type { AdmissionsApplicationSummary } from "../../types/admissions";
vi.mock("sweetalert2", () => ({ default: { fire: vi.fn() } }));
Object.assign(globalThis, { ref, computed });
const request = vi.fn(),
  showError = vi.fn();
vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: String }));
vi.stubGlobal("useEmhareConfirm", () => ({ showError }));
function render(staff: boolean, status = "UNDER_REVIEW", requested = false) {
  return mount(EmhareApplicationWithdrawal, {
    props: {
      application: {
        id: "case",
        status,
        withdrawalRequestedAt: requested ? "2026-04-01" : null,
        withdrawalRequestReason: "Health reasons",
        withdrawnAt: status === "WITHDRAWN" ? "2026-04-02" : null,
      } as AdmissionsApplicationSummary,
      applicant: !staff,
      canRecord: staff,
    },
    global: { stubs: { UButton: { props: ["label"], template: "<button>{{label}}</button>" } } },
  });
}
describe("application withdrawal", () => {
  beforeEach(() => vi.clearAllMocks());
  it.each([true, false])(
    "records an attributed command and waits for a successful save (staff %s)",
    async (staff) => {
      const view = render(staff);
      const reason = "Original signed withdrawal request";
      vi.mocked(Swal.fire).mockResolvedValue({ isConfirmed: true, value: reason } as any);
      request.mockRejectedValueOnce(new Error("Conversion in progress")).mockResolvedValueOnce({});
      await view.get("button").trigger("click");
      await flushPromises();
      expect(showError).toHaveBeenCalled();
      expect(view.emitted("saved")).toBeUndefined();
      await view.get("button").trigger("click");
      await flushPromises();
      expect(request).toHaveBeenLastCalledWith(
        "/api/admissions/applications/case/withdrawal/" + (staff ? "decision" : "request"),
        { method: "POST", body: { reason } },
      );
      expect(view.emitted("saved")).toHaveLength(1);
    },
  );
  it("shows a pending request and preserves converted or withdrawn cases", () => {
    expect(render(false, "UNDER_REVIEW", true).text()).toContain("Health reasons");
    expect(render(false, "UNDER_REVIEW", true).find("button").exists()).toBe(false);
    expect(render(true, "CONVERTED").find("button").exists()).toBe(false);
    expect(render(false, "WITHDRAWN").text()).toContain("Application withdrawn");
  });
  it("lets the operator cancel the decision dialog", async () => {
    const view = render(true);
    vi.mocked(Swal.fire).mockResolvedValueOnce({ isConfirmed: false } as any);
    await view.get("button").trigger("click");
    await flushPromises();
    expect(request).not.toHaveBeenCalled();
  });
});
