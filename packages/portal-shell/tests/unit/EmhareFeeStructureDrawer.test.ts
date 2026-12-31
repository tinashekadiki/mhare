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
let notify: ReturnType<typeof vi.fn>;
beforeEach(() => {
  const context = operationalContext();
  const { request } = context;
  notify = context.notify;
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

  it("stages edits and only applies them to the draft on confirmation", async () => {
    await render();
    const edit = () => wrapper.get('[aria-label="Edit line item"]').trigger("click");
    await edit();
    const modal = wrapper.get("#edit-charge");
    await modal.get('[data-label="Fee name"] input').setValue("Revised tuition");
    await modal.trigger("submit");
    expect(wrapper.get("[role=alert]").text()).toContain("amount");
    await modal.get('[data-label="Amount"] input').setValue("30");
    await modal.trigger("submit");
    expect(wrapper.find("#edit-charge").exists()).toBe(false);
    expect(wrapper.text()).toContain("US$30.00");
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
    await wrapper.get('[aria-label="Edit line item"]').trigger("click");
    expect(wrapper.get<HTMLInputElement>('[data-label="Fee code"] input').element.value).toBe(
      "TUITION",
    );
    expect(
      wrapper.get<HTMLInputElement>('[data-label="Receivable account"] input').element.value,
    ).toBe("AR-STUDENT");
    expect(wrapper.text()).toContain("US$125.00");
  });

  it("validates new lines and prevents duplicate codes", async () => {
    await render();
    await wrapper.get('[aria-label="New line definition"]').trigger("click");
    const modal = wrapper.get("#edit-charge");
    await modal.trigger("submit");
    expect(wrapper.get("[role=alert]").text()).toContain("posting accounts");
    await setField(wrapper, "Fee code", "tuition");
    await setField(wrapper, "Fee name", "Tuition");
    await modal.trigger("submit");
    expect(wrapper.get("[role=alert]").text()).toContain("already");
    await setField(wrapper, "Fee code", "LAB");
    await modal.get('[data-label="Amount"] input').setValue("25");
    await modal.trigger("submit");
    expect(wrapper.get("tbody").findAll("tr")).toHaveLength(2);
    await wrapper.findAll('[aria-label="Remove fee line"]')[1]!.trigger("click");
    expect(wrapper.get("tbody").findAll("tr")).toHaveLength(1);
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
  await wrapper.get('[aria-label="Edit line item"]').trigger("click");
  expect(wrapper.find('[data-label="Fee code"]').exists()).toBe(true);
});

it("adds a line to the table and opens inline definitions separately", async () => {
  await render();
  expect(wrapper.get("table").text()).toContain("Posting accounts");
  await wrapper.get('[aria-label="Add line item"]').trigger("click");
  expect(wrapper.findAll('[data-label="Amount"]')).toHaveLength(2);
  await wrapper.get('[aria-label="New line definition"]').trigger("click");
  expect(wrapper.find('[data-label="Fee name"]').exists()).toBe(true);
});

it("edits structure fields and discards unconfirmed line changes", async () => {
  await render();
  await setField(wrapper, "Structure code", "UZ-LEVY");
  await setField(wrapper, "Structure name", "Student services");
  await setField(wrapper, "Description", "Annual fees");
  await setField(wrapper, "Scope level", "ACADEMIC_UNIT");
  expect(wrapper.find('[data-label="Academic unit"]').exists()).toBe(true);
  await setField(wrapper, "Scope level", "PROGRAMME");
  expect(wrapper.find('[data-label="Programme"]').exists()).toBe(true);
  await setField(wrapper, "Fee class", "ACCOMMODATION");
  expect(wrapper.find('[data-label="Scope level"]').exists()).toBe(false);
  await setField(wrapper, "Transaction currency", "ZWG");
  expect(wrapper.text()).toContain("valid exchange rate");
  await setField(wrapper, "Invoice description", "Campus room");
  await wrapper.get('[aria-label="Edit line item"]').trigger("click");
  const modal = wrapper.get("#edit-charge");
  await modal.get('[data-label="Invoice description"] input').setValue("Changed");
  await modal.get('[data-label="Receivable account"] input').setValue("CHANGED");
  await modal.get('[data-label="Revenue account"] input').setValue("CHANGED");
  await wrapper
    .findAll("button")
    .find((button) => button.text() === "Cancel")!
    .trigger("click");
  expect(
    wrapper.get<HTMLInputElement>('[data-label="Invoice description"] input').element.value,
  ).toBe("Campus room");
  expect(wrapper.text()).not.toContain("CHANGED");
  await wrapper
    .findAll("button")
    .find((button) => button.text() === "Cancel")!
    .trigger("click");
  expect(wrapper.emitted("update:open")).toContainEqual([false]);
});

it("prompts for verification without excluding authorised System Admin decisions", async () => {
  await render();
  const vm = wrapper.vm as any;
  Object.assign(vm.form, { code: "TEST", name: "Test schedule", programmeLevelId: "level" });
  vm.form.lines[0].amount = 10;
  await vm.createStructure();
  expect(notify).toHaveBeenCalledWith(
    expect.objectContaining({
      description: "Review the charges and record approval before billing.",
    }),
  );
});
