// Author: Tinashe K
import "../../../../tests/unit/support/finance-register";
import { flushPromises, mount, type VueWrapper } from "@vue/test-utils";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import FeeStructureDrawer from "../../components/domain/finance/EmhareFeeStructureDrawer.vue";
import {
  operationalContext,
  operationalStubs,
  setField,
} from "../../../../tests/unit/support/operational-page";

let wrapper: VueWrapper;
beforeEach(() => {
  const { request } = operationalContext();
  request.mockResolvedValue({
    items: [
      {
        id: "tuition",
        code: "TUITION",
        name: "Tuition",
        receivableAccountCode: "AR-STUDENT",
        revenueAccountCode: "REV-TUITION",
      },
    ],
    totalElements: 1,
  });
});
afterEach(() => {
  wrapper?.unmount();
  vi.unstubAllGlobals();
});

async function render() {
  wrapper = mount(FeeStructureDrawer, {
    props: {
      open: false,
      canReadCatalogue: true,
      initialContext: "ACADEMIC",
      academicOverview: null,
      applicantCategories: [],
      catalogues: [
        {
          id: "tuition",
          code: "TUITION",
          name: "Tuition",
          chargeType: "PROGRAMME",
          receivableAccountCode: "AR-STUDENT",
          revenueAccountCode: "REV-TUITION",
          baseCurrencyCode: "USD",
          status: "ACTIVE",
          preparedByUserId: "maker",
          version: 0,
          rules: [],
        },
      ],
    },
    global: {
      stubs: { ...operationalStubs, UInputNumber: operationalStubs.UInput, UDropdownMenu: true },
    },
  });
  await wrapper.setProps({ open: true });
  await flushPromises();
}

describe("fee structure compact editor", () => {
  it("uses the full-width page workspace", async () => {
    await render();
    expect(wrapper.getComponent(operationalStubs.EmhareRecordDrawer).attributes("page-width")).toBe(
      "full",
    );
  });

  it("keeps all eight inline-definition fields in one responsive two-row desktop grid", async () => {
    await render();
    const fields = wrapper.findAll('[data-label="Reuse definition"]')[0]!.element.parentElement!;
    expect(fields.classList.contains("@3xl:grid-cols-4")).toBe(true);
    expect(fields.classList.contains("@xl:grid-cols-2")).toBe(true);
    expect(fields.classList.contains("grid-cols-1")).toBe(true);
    expect([...fields.children].map((field) => field.getAttribute("data-label"))).toEqual([
      "Reuse definition",
      "Fee code",
      "Fee name",
      "Amount",
      "Invoice description",
      "Receivable account",
      "Revenue account",
      "Tax code",
    ]);
  });

  it("retains amount editing and restores inline fields after clearing a reused definition", async () => {
    await render();
    await setField(wrapper, "Amount", "125");
    expect(wrapper.text()).toContain("US$125.00");
    await setField(wrapper, "Reuse definition", "tuition");
    expect(wrapper.find('[data-label="Fee code"]').exists()).toBe(false);
    expect(wrapper.find('[data-label="Receivable account"]').exists()).toBe(false);
    expect(wrapper.find('[data-label="Invoice description"]').exists()).toBe(true);
    await setField(wrapper, "Reuse definition", "");
    expect(wrapper.get<HTMLInputElement>('[data-label="Fee code"] input').element.value).toBe(
      "TUITION",
    );
    expect(
      wrapper.get<HTMLInputElement>('[data-label="Receivable account"] input').element.value,
    ).toBe("AR-STUDENT");
    expect(wrapper.text()).toContain("US$125.00");
  });

  it("keeps an unnamed line identifiable while its posting accounts are being edited", async () => {
    await render();
    await setField(wrapper, "Fee name", "");
    await setField(wrapper, "Receivable account", "");
    await setField(wrapper, "Revenue account", "");
    expect(wrapper.get("h4").text()).toBe("New fee line");
    expect(wrapper.text()).toContain("Receivable account → Revenue account");
  });

  it("preserves the application-specific amount label in the compact editor", async () => {
    await render();
    await wrapper.setProps({ initialContext: "APPLICATION" });
    expect(wrapper.find('[data-label="Application fee amount"]').exists()).toBe(true);
    expect(wrapper.find('[data-label="Amount"]').exists()).toBe(false);
  });
});
it("keeps inline entry available when catalogue lookup is not permitted", async () => {
  await render();
  await wrapper.setProps({ canReadCatalogue: false });
  expect(wrapper.find('[data-label="Reuse definition"]').exists()).toBe(false);
  expect(wrapper.find('[data-label="Fee code"]').exists()).toBe(true);
});
