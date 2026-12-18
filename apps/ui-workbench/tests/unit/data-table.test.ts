// Author: Tinashe K
import { expect, it, vi } from "vitest";
import { mount } from "@vue/test-utils";
import { ref, computed } from "vue";
import Example from "../../pages/data-table.vue";
it("demonstrates filters, paging and sorting on the shared table", async () => {
  vi.stubGlobal("definePageMeta", vi.fn());
  vi.stubGlobal("ref", ref);
  vi.stubGlobal("computed", computed);
  try {
    const page = mount(Example, {
      global: {
        stubs: {
          UDashboardPanel: { template: '<slot name="body"/>' },
          EmharePageHeader: true,
          EmhareMoneyDisplay: true,
          EmhareDescriptionList: true,
          EmhareStatusPill: true,
          EmhareDataTable: {
            name: "EmhareDataTable",
            props: ["rows", "state", "total"],
            template:
              '<div>{{total}} {{state.pageSize}} {{rows[0].status}}<template v-for="row in rows"><slot name="status-cell" :value="row.status"/><slot name="fee-cell" :value="row.fee"/><slot name="expanded-row" :row="row"/></template></div>',
          },
        },
      },
    });
    expect(page.text()).toContain("12 25");
    const table = page.findComponent({ name: "EmhareDataTable" });
    table.vm.$emit("update:state", {
      page: 1,
      pageSize: 25,
      filters: [{ key: "status", value: "Paid" }],
    });
    await page.vm.$nextTick();
    expect(page.text()).toContain("Paid");
  } finally {
    vi.unstubAllGlobals();
  }
});
