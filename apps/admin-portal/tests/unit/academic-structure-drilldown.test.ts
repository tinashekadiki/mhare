import { academicQueries } from "../../../../tests/unit/support/academic-register";
// Author: Tinashe K

import { flushPromises, mount } from "@vue/test-utils";
import { defineComponent, ref } from "vue";
import { describe, expect, it, vi } from "vitest";
import EmhareDeletedRegisterPanel from "../../../../packages/portal-shell/components/tables/EmhareDeletedRegisterPanel.vue";
import AcademicStructurePage from "../../pages/operations/academic-structure.vue";
import { clickButton, operationalContext } from "../../../../tests/unit/support/operational-page";
import { registerStubs } from "../../../../tests/unit/support/register-page";

const programmeVersions = defineComponent({
  props: ["programme"],
  template: "<h2>Curriculum versions for {{ programme.name }}</h2>",
});

function unit(id: string, name: string, parentId: string | null) {
  return {
    id,
    code: id,
    name,
    parentId,
    academicUnitTypeId: parentId ? "DEPARTMENT" : "FACULTY",
    academicUnitTypeCode: parentId ? "DEPARTMENT" : "FACULTY",
    status: "ACTIVE",
  };
}

function programme(id: string, name: string, owningAcademicUnitId: string) {
  return { id, code: id, name, owningAcademicUnitId, status: "ACTIVE" };
}

describe("Academic Structure drill-down", () => {
  it("browses direct child units and owned programmes and returns to each parent", async () => {
    operationalContext();
    vi.stubGlobal("useCompactRegisterAction", () => ({ bind: vi.fn() }));
    const overview = ref({
      academicUnitTypes: [
        { id: "FACULTY", name: "Faculty", leafAllowed: false, levelOrder: 1, status: "ACTIVE" },
        {
          id: "DEPARTMENT",
          name: "Department",
          leafAllowed: true,
          levelOrder: 2,
          status: "ACTIVE",
        },
      ],
      academicUnits: [
        unit("science", "Faculty of Science", null),
        unit("arts", "Faculty of Arts", null),
        unit("computing", "Computing Department", "science"),
        unit("maths", "Mathematics Department", "science"),
        unit("physics", "Physics Department", "science"),
        unit("history", "History Department", "arts"),
        unit("law", "Faculty of Law", null),
      ],
      programmes: [
        programme("bsc", "Bachelor of Computing", "computing"),
        { ...programme("bsc-old", "Former Computing Programme", "computing"), status: "INACTIVE" },
        programme("bmath", "Bachelor of Mathematics", "maths"),
        programme("ba", "Bachelor of History", "history"),
      ],
    });
    vi.stubGlobal("useAcademicSetup", () => ({
      overview,
      loading: ref(false),
      loadError: ref(""),
      ensureOverview: vi.fn(),
    }));
    const wrapper = mount(AcademicStructurePage, {
      global: {
        stubs: { ...registerStubs, EmhareProgrammeCurriculumVersions: programmeVersions },
      },
    });
    await flushPromises();

    await wrapper.get('button[aria-label="Open Faculty of Science"]').trigger("click");
    expect(wrapper.text()).toContain("Faculty of Science");
    expect(wrapper.text()).toContain("Computing Department");
    expect(wrapper.text()).toContain("Mathematics Department");
    expect(wrapper.text()).not.toContain("History Department");

    await wrapper.get('button[aria-label="Open Computing Department"]').trigger("click");
    await clickButton(wrapper, "Change parent");
    expect(wrapper.vm).toMatchObject({
      academicUnitForm: { id: "computing", parentId: "science" },
    });
    expect(wrapper.text()).toContain("Bachelor of Computing");
    expect(wrapper.text()).not.toContain("Bachelor of Mathematics");
    expect(wrapper.text()).not.toContain("Bachelor of History");
    expect(wrapper.get('[data-record-id="bsc-old"] [data-tone="neutral"]').text()).toBe("INACTIVE");

    await wrapper.get('button[aria-label="Open Bachelor of Computing"]').trigger("click");
    expect(wrapper.text()).toContain("Curriculum versions for Bachelor of Computing");

    await clickButton(wrapper, "Computing Department");
    expect(wrapper.text()).toContain("Bachelor of Computing");
    await clickButton(wrapper, "Faculty of Science");
    expect(wrapper.text()).toContain("Mathematics Department");
    await wrapper.get('button[aria-label="Open Physics Department"]').trigger("click");
    expect(wrapper.text()).toContain("This academic unit has no programmes.");
    await clickButton(wrapper, "All academic units");
    expect(wrapper.text()).toContain("Faculty of Arts");
    await wrapper.get('button[aria-label="Open Faculty of Law"]').trigger("click");
    expect(wrapper.text()).toContain("This academic unit has no child units.");
    wrapper.unmount();
    vi.unstubAllGlobals();
  });

  it("returns from a deleted unit to the deleted register without mixing in current units", async () => {
    const context = operationalContext();
    const deletedUnits = [
      unit("deleted", "Deleted Faculty", null),
      unit("child", "Deleted Department", "deleted"),
    ];
    const confirmAction = vi.fn().mockResolvedValue(false);
    vi.stubGlobal("useEmhareConfirm", () => ({ confirmAction }));
    const priorUrl = window.location.href;
    window.history.replaceState(null, "", "?status=deleted");
    vi.stubGlobal("useCompactRegisterAction", () => ({ bind: vi.fn() }));
    vi.stubGlobal("useAcademicSetup", () => ({
      overview: ref({
        academicUnits: [unit("current", "Current Faculty", null)],
        academicUnitTypes: [
          { id: "FACULTY", levelOrder: 1 },
          { id: "DEPARTMENT", levelOrder: 2 },
        ],
      }),
      deleted: { academicUnits: deletedUnits },
      loading: ref(false),
      loadError: ref(""),
      ensureOverview: vi.fn(),
    }));
    const wrapper = mount(AcademicStructurePage, {
      global: {
        stubs: {
          ...registerStubs,
          EmhareDeletedRegisterPanel,
          EmhareRecordStatusSelect: true,
        },
      },
    });
    try {
      await flushPromises();
      expect(academicQueries("academicUnits")).toContainEqual(
        expect.objectContaining({ deleted: true, page: 0, size: 25 }),
      );
      expect(wrapper.text()).toContain("Deleted Faculty");
      expect(wrapper.text()).not.toContain("Current Faculty");
      const actions = wrapper.get('[data-record-id="deleted"]').findAll("button");
      expect(actions.map((button) => button.attributes("aria-label"))).toEqual([
        "Restore",
        "Edit",
        "Permanently delete",
      ]);
      expect(wrapper.get('[data-record-id="child"]').text()).not.toContain("Permanently delete");
      await actions[0]!.trigger("click");
      await actions[2]!.trigger("click");
      expect(confirmAction).toHaveBeenCalledTimes(2);
      await actions[1]!.trigger("click");
      expect(wrapper.text()).toContain("Edit academic unit");
      await wrapper.get('[data-record-id="child"]').findAll("button")[1]!.trigger("click");
      const view = wrapper.vm as unknown as {
        parentItems: object[];
        saveAcademicUnit: () => Promise<void>;
      };
      expect(view.parentItems).toContainEqual({
        label: "deleted · Deleted Faculty (deleted)",
        value: "deleted",
        disabled: true,
      });
      await view.saveAcademicUnit();
      expect(context.request.mock.calls[0]?.[1].body).not.toHaveProperty("parentId");
    } finally {
      wrapper.unmount();
      window.history.replaceState(null, "", priorUrl);
      vi.unstubAllGlobals();
    }
  });

  it.each([true, false])(
    "opens an eligible parent by link and respects the create-child action (%s)",
    async (createChild) => {
      operationalContext();
      const previous = window.location.href;
      window.history.replaceState(
        null,
        "",
        createChild ? "?unitId=science&action=create-child" : "?unitId=science",
      );
      const bind = vi.fn();
      vi.stubGlobal("useCompactRegisterAction", () => ({ bind }));
      vi.stubGlobal("useAcademicSetup", () => ({
        overview: ref({
          academicUnitTypes: [
            { id: "FACULTY", name: "Faculty", levelOrder: 1, status: "ACTIVE" },
            { id: "DEPARTMENT", name: "Department", levelOrder: 2, status: "ACTIVE" },
          ],
          academicUnits: [unit("science", "Science", null)],
        }),
      }));
      const wrapper = mount(AcademicStructurePage, { global: { stubs: registerStubs } });
      try {
        await flushPromises();
        const vm = wrapper.vm as any;
        expect(vm.academicUnitModalOpen).toBe(createChild);
        if (createChild)
          expect(vm.academicUnitForm).toMatchObject({
            academicUnitTypeId: "DEPARTMENT",
            parentId: "science",
          });
        bind.mock.calls[1]![3]();
        await flushPromises();
        expect(bind.mock.calls[1]![1]()).toHaveLength(2);
        await wrapper.get('input[aria-label="Search academic structure"]').setValue("Faculty");
        expect(vm.search).toBe("Faculty");
        bind.mock.calls[0]![3]();
        expect(bind.mock.calls[0]![1]()).toEqual([]);
      } finally {
        wrapper.unmount();
        window.history.replaceState(null, "", previous);
        vi.unstubAllGlobals();
      }
    },
  );
  it("shows a parent label for a legacy child without depth metadata and starts an empty hierarchy at level one", async () => {
    operationalContext();
    vi.stubGlobal("useCompactRegisterAction", () => ({ bind: vi.fn() }));
    vi.stubGlobal("useAcademicSetup", () => ({
      overview: ref({
        academicUnitTypes: [],
        academicUnits: [
          unit("science", "Science", null),
          { ...unit("maths", "Maths", "science"), parentName: "Science" },
        ],
      }),
    }));
    const wrapper = mount(AcademicStructurePage, { global: { stubs: registerStubs } });
    await flushPromises();
    const vm = wrapper.vm as any;
    expect(vm.nextLevelOrder).toBe(1);
    expect(wrapper.text()).toContain("Under Science");
    expect(vm.displayedUnitRows.map((row: any) => row.depth)).toEqual([0, 1]);
    vm.openAcademicUnitCreation();
    expect(vm.academicUnitForm.academicUnitTypeId).toBe("");
    wrapper.unmount();
    vi.unstubAllGlobals();
  });

  it.each([true, false])(
    "discards stale breadcrumb errors when moving between units (stale=%s)",
    async (stale) => {
      const { showError } = operationalContext();
      vi.stubGlobal("useCompactRegisterAction", () => ({ bind: vi.fn() }));
      vi.stubGlobal("useAcademicSetup", () => ({
        overview: ref({
          academicUnitTypes: [],
          academicUnits: [unit("maths", "Maths", "science")],
        }),
      }));
      const wrapper = mount(AcademicStructurePage, { global: { stubs: registerStubs } });
      await flushPromises();
      const vm = wrapper.vm as any;
      let fail = () => {};
      vi.spyOn(vm.unitRegister, "find").mockImplementationOnce(
        () =>
          new Promise((_, reject) => {
            fail = () => reject(new Error("offline"));
          }),
      );
      vm.openUnit("maths");
      await flushPromises();
      if (stale) {
        vm.openUnit(null);
        await flushPromises();
      }
      fail();
      await flushPromises();
      expect(showError).toHaveBeenCalledTimes(stale ? 0 : 1);
      wrapper.unmount();
      vi.unstubAllGlobals();
    },
  );
});
