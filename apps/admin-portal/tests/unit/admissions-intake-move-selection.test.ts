// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { defineComponent, ref } from "vue";
import { it, expect, vi } from "vitest";
import WorkList from "../../pages/operations/admissions/index.vue";
import {
  operationalContext,
  operationalStubs,
} from "../../../../tests/unit/support/operational-page";

const move = defineComponent({
  props: ["cases"],
  emits: ["saved"],
  template:
    '<button @click="$emit(\'saved\')">Move {{cases.map(row=>row.applicationNumber).join(",")}}</button>',
});
it.each([true, false])(
  "shows selected cases only to a move officer, granted %s",
  async (allowed) => {
    const api = operationalContext();
    vi.stubGlobal("useRoute", () => ({ query: {} }));
    vi.stubGlobal("useEmhareAuth", () => ({
      hasPermission: (code: string) => code === "ADMISSIONS_INTAKE_MOVE" && allowed,
    }));
    vi.stubGlobal("useAcademicPeriodContext", () => ({
      ensureAcademicPeriods: vi.fn(),
      selectedAcademicPeriodId: ref(null),
      selectedAcademicYearId: ref(null),
    }));
    const cases = ["A1", "A2"].map((applicationNumber) => ({
      applicationNumber,
      applicationId: applicationNumber,
      intakeId: "intake",
      stage: "VERIFICATION",
      outcome: "SUBMITTED",
      paymentState: "PAID",
      blockers: [],
      lastActivityAt: "2027-02-01T00:00:00Z",
    }));
    const data = (content: typeof cases) => ({
      content,
      totalElements: content.length,
      totalPages: 1,
    });
    api.request.mockResolvedValue(data(cases));
    const wrapper = mount(WorkList, {
      global: { stubs: { ...operationalStubs, EmhareIntakeMove: move } },
    });
    try {
      await flushPromises();
      const boxes = wrapper.findAll('input[type="checkbox"]');
      expect(boxes).toHaveLength(allowed ? 2 : 0);
      if (allowed) {
        await boxes[0]!.setValue(true);
        await boxes[1]!.setValue(true);
        const panel = wrapper.getComponent(move);
        expect(panel.props("cases")).toEqual(cases);
        api.request.mockResolvedValue(data([cases[1]!]));
        panel.vm.$emit("saved");
        await flushPromises();
        expect(panel.props("cases")).toEqual([cases[1]]);
      } else expect(wrapper.findComponent(move).exists()).toBe(false);
    } finally {
      wrapper.unmount();
      vi.unstubAllGlobals();
    }
  },
);
