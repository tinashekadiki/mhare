import {
  academicQueries,
  readCount,
  waitForSearch,
} from "../../../../tests/unit/support/academic-register";
// Author: Tinashe K

import { computed, nextTick, onMounted, reactive, ref, watch } from "vue";
import { flushPromises, mount, shallowMount } from "@vue/test-utils";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { AcademicModuleSummary } from "../../../../packages/portal-shell/types/academic";
import { clickButton, operationalStubs } from "../../../../tests/unit/support/operational-page";
import { registerStubs } from "../../../../tests/unit/support/register-page";

Object.assign(globalThis, { computed, nextTick, onMounted, reactive, ref, watch });
vi.stubGlobal("definePageMeta", vi.fn());

describe("Module catalogue editing", () => {
  const moduleRecord: AcademicModuleSummary = {
    id: "module-1",
    code: "CSC101",
    name: "Communication Skills",
    description: "Academic communication fundamentals.",
    owningAcademicUnitId: "unit-1",
    owningAcademicUnitName: "Computer Science Department",
    creditValue: 10,
    academicLevel: 1,
    status: "DRAFT",
    legacyCourseCode: "CS101",
    version: 3,
  };

  const request = vi.fn<(...argumentsList: unknown[]) => Promise<unknown>>();
  const toastAdd = vi.fn();
  const loading = ref(false);
  const loadError = ref("");
  const owner = {
    id: "unit-1",
    code: "CS",
    name: "Computer Science Department",
    status: "ACTIVE",
    academicUnitTypeId: "type-1",
    parentId: null,
  };
  const overview = ref({
    modules: [moduleRecord],
    academicUnitTypes: [{ id: "type-1", status: "ACTIVE", leafAllowed: true }],
    academicUnits: [owner],
  });

  beforeEach(() => {
    vi.clearAllMocks();
    overview.value.modules = [moduleRecord];
    overview.value.academicUnits = [owner];
    loading.value = false;
    loadError.value = "";
    vi.stubGlobal("useEmhareApi", () => ({
      request,
      errorMessage: (error: Error) => error.message,
    }));
    vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => true }));
    vi.stubGlobal("useToast", () => ({ add: toastAdd }));
    vi.stubGlobal("useEmhareConfirm", () => ({ confirmAction: vi.fn(), showError: vi.fn() }));
    vi.stubGlobal("navigateTo", vi.fn());
    vi.stubGlobal("useAcademicSetup", () => ({
      overview,
      loading,
      loadError,
      ensureOverview: vi.fn(async () => undefined),
    }));
  });

  it("defaults to current Modules and opens the archive explicitly from a deleted record", async () => {
    const priorUrl = window.location.href;
    window.history.replaceState(null, "", "?status=deleted");
    request.mockResolvedValue([]);
    const ModulePage = (await import("../../pages/operations/modules.vue")).default;
    const wrapper = shallowMount(ModulePage);
    const viewModel = wrapper.vm as unknown as { statusFilter: string };
    try {
      await flushPromises();
      expect(viewModel.statusFilter).toBe("DELETED");
      expect(academicQueries("modules")).toContainEqual(
        expect.objectContaining({ deleted: true, page: 0, size: 25 }),
      );
      viewModel.statusFilter = "ALL_WITH_DELETED";
      await flushPromises();
      expect(academicQueries("modules").filter((params) => params?.deleted)).toHaveLength(1);
      viewModel.statusFilter = "ACTIVE";
      await flushPromises();
      expect(academicQueries("modules").filter((params) => params?.deleted)).toHaveLength(1);
    } finally {
      wrapper.unmount();
      window.history.replaceState(null, "", priorUrl);
      request.mockImplementation(async () => undefined);
    }
  });

  async function renderRegister() {
    const ModulePage = (await import("../../pages/operations/modules.vue")).default;
    const wrapper = mount(ModulePage, {
      global: {
        stubs: {
          ...registerStubs,
          EmhareRecordDrawer: operationalStubs.EmhareRecordDrawer,
          EmhareOwnedCatalogueImport: true,
          UPopover: { template: '<div><slot /><slot name="content" /></div>' },
          NuxtLink: { props: ["to"], template: '<a :href="to"><slot /></a>' },
        },
      },
    });
    await flushPromises();
    return wrapper;
  }

  it("renders the owner-scoped register and keeps status counts independent of filters", async () => {
    overview.value.modules.push({
      ...moduleRecord,
      id: "module-2",
      code: "CSC201",
      name: "Databases",
      status: "ACTIVE",
    });
    window.history.replaceState({}, "", "?unitId=unit-1");
    const wrapper = await renderRegister();
    try {
      expect(wrapper.text()).toContain("Back to Academic Structure");
      expect(wrapper.text()).toContain("1 active · 1 draft");
      expect(wrapper.text()).toContain("Active Modules can be reused");
      await wrapper.get('input[aria-label="Search Modules"]').setValue("databases");
      await waitForSearch();
      expect(
        wrapper.findAll("[data-record-id]").map((row) => row.attributes("data-record-id")),
      ).toEqual(["module-2"]);
      await wrapper.get('select[aria-label="Module status"]').setValue("DRAFT");
      await flushPromises();
      expect(wrapper.text()).toContain("No Modules match this view");
      expect(wrapper.text()).toContain("1 active · 1 draft");
      await wrapper.get('button[aria-label="Refresh"]').trigger("click");
      expect(readCount("academicUnits")).toBe(2);
      await clickButton(wrapper, "New Module");
      expect(wrapper.get('[role="dialog"]').text()).toContain("Create Module");
      expect(
        wrapper.get('[data-label="Owning academic unit"] select').attributes("disabled"),
      ).toBeDefined();
    } finally {
      wrapper.unmount();
      window.history.replaceState({}, "", "/");
    }
  });

  it("shows missing-owner guidance after loading and surfaces catalogue errors", async () => {
    overview.value.academicUnits = [];
    loadError.value = "Catalogue read failed";
    const wrapper = await renderRegister();
    await nextTick();
    expect(wrapper.text()).toContain("No eligible academic owner");
    expect(wrapper.text()).toContain("Catalogue read failed");
    wrapper.unmount();
  });

  it("opens the existing Module editor from an edit link", async () => {
    window.history.replaceState({}, "", "?edit=module-1");
    try {
      const ModulePage = (await import("../../pages/operations/modules.vue")).default;
      const wrapper = shallowMount(ModulePage);
      await flushPromises();
      expect(wrapper.vm).toMatchObject({ moduleModalOpen: true, moduleForm: { id: "module-1" } });
      wrapper.unmount();
    } finally {
      window.history.replaceState({}, "", "/");
    }
  });

  it("changes the owner and code of an active Module", async () => {
    overview.value.modules = [{ ...moduleRecord, status: "ACTIVE" }];
    overview.value.academicUnits.push({ ...owner, id: "new", code: "IT", name: "IT" });
    const wrapper = await renderRegister();
    await clickButton(wrapper, "Edit");
    const selector = wrapper.get('[data-label="Owning academic unit"] select');
    expect(selector.attributes("disabled")).toBeUndefined();
    await selector.setValue("new");
    expect(wrapper.get('[data-label="Module code"] input').attributes("disabled")).toBeUndefined();
    await wrapper.get('[data-label="Module code"] input').setValue("CSC102");
    await wrapper.get("#module-form").trigger("submit");
    expect(request).toHaveBeenCalledWith("/api/academic/modules/module-1", {
      method: "PUT",
      body: expect.objectContaining({
        owningAcademicUnitId: "new",
        code: "CSC102",
        expectedVersion: 3,
      }),
    });
    wrapper.unmount();
  });

  it("prefills a Module and sends the optimistic update payload", async () => {
    const wrapper = await renderRegister();
    const viewModel = wrapper.vm as unknown as {
      moduleModalOpen: boolean;
      moduleForm: Record<string, unknown> & { name: string };
      editModule: (module: AcademicModuleSummary) => void;
      saveModule: () => Promise<void>;
    };

    viewModel.editModule(moduleRecord);
    expect(viewModel.moduleModalOpen).toBe(true);
    expect(viewModel.moduleForm).toMatchObject({
      id: "module-1",
      owningAcademicUnitId: "unit-1",
      code: "CSC101",
      name: "Communication Skills",
      creditValue: 10,
      academicLevel: 1,
      expectedVersion: 3,
    });

    viewModel.moduleForm.name = "Professional Communication Skills";
    await viewModel.saveModule();
    await flushPromises();

    expect(request).toHaveBeenCalledWith("/api/academic/modules/module-1", {
      method: "PUT",
      body: {
        owningAcademicUnitId: "unit-1",
        code: "CSC101",
        name: "Professional Communication Skills",
        description: "Academic communication fundamentals.",
        creditValue: 10,
        academicLevel: 1,
        legacyCourseCode: "CS101",
        expectedVersion: 3,
      },
    });
    expect(readCount("academicUnits")).toBe(2);
    expect(toastAdd).toHaveBeenCalledWith(expect.objectContaining({ title: "Module updated" }));
    expect(viewModel.moduleModalOpen).toBe(false);
  });
});
