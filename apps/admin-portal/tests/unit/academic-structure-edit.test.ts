import { readCount } from "../../../../tests/unit/support/academic-register";
// Author: Tinashe K
import { operationalStubs } from "../../../../tests/unit/support/operational-page";

import { computed, nextTick, onMounted, reactive, ref, watch } from "vue";
import { flushPromises, shallowMount } from "@vue/test-utils";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type {
  AcademicUnitSummary,
  AcademicUnitTypeSummary,
} from "../../../../packages/portal-shell/types/academic";

Object.assign(globalThis, { computed, nextTick, onMounted, reactive, ref, watch });
vi.stubGlobal("definePageMeta", vi.fn());

describe("Academic structure hierarchy-level editing", () => {
  const unitType: AcademicUnitTypeSummary = {
    id: "unit-type-1",
    code: "FACULTY",
    name: "Faculty",
    levelOrder: 1,
    leafAllowed: false,
    status: "ACTIVE",
    version: 4,
  };

  const request = vi.fn<(...argumentsList: unknown[]) => Promise<unknown>>();
  const toastAdd = vi.fn();
  const showError = vi.fn(async () => undefined);
  const confirmAction = vi.fn<() => Promise<boolean>>();
  const errorMessage = vi.fn(() => "The hierarchy level changed elsewhere.");

  beforeEach(() => {
    vi.stubGlobal("useEmhareAuth", () => ({
      hasPermission: () => true,
      hasPermissionPrefix: () => true,
    }));
    vi.stubGlobal("useCompactRegisterAction", () => ({ bind: vi.fn() }));
    vi.clearAllMocks();
    vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage }));
    vi.stubGlobal("useToast", () => ({ add: toastAdd }));
    vi.stubGlobal("useEmhareConfirm", () => ({ showError, confirmAction }));
    vi.stubGlobal("useAcademicSetup", () => ({
      overview: ref({ academicUnitTypes: [unitType], academicUnits: [] }),
      loading: ref(false),
      loadError: ref(null),
      ensureOverview: vi.fn(async () => undefined),
    }));
  });

  it("changes a department to a root type without submitting its former parent", async () => {
    const page = (await import("../../pages/operations/academic-structure.vue")).default;
    const wrapper = shallowMount(page);
    const view = wrapper.vm as any;
    view.editAcademicUnit({
      id: "maths",
      code: "MATH",
      name: "Maths",
      parentId: "science",
      academicUnitTypeId: "dept",
      version: 7,
    });
    view.changeUnitType(unitType.id);
    expect(view.academicUnitForm.parentId).toBe("");
    await view.saveAcademicUnit();
    expect(request).toHaveBeenCalledWith("/api/academic/units/maths", {
      method: "PUT",
      body: expect.objectContaining({ academicUnitTypeId: unitType.id, expectedVersion: 7 }),
    });
    expect(request.mock.calls[0]?.[1]).not.toHaveProperty("body.parentId");
    wrapper.unmount();
  });

  it("offers only eligible parents and omits actions for create-only staff", async () => {
    const faculty = {
      id: "science",
      code: "SCI",
      name: "Science",
      academicUnitTypeId: unitType.id,
      status: "ACTIVE",
    };
    const department = { ...unitType, id: "department", levelOrder: 2 };
    vi.stubGlobal("useEmhareAuth", () => ({
      hasPermission: (permission: string) => permission.endsWith("_CREATE"),
      hasPermissionPrefix: () => true,
    }));
    vi.stubGlobal("useAcademicSetup", () => ({
      overview: ref({
        academicUnitTypes: [unitType, department],
        academicUnits: [
          faculty,
          { ...faculty, id: "disabled", status: "INACTIVE" },
          { ...faculty, id: "owner" },
          { ...faculty, id: "module-owner" },
          { ...faculty, id: "leaf", academicUnitTypeId: department.id },
        ],
        programmes: [{ owningAcademicUnitId: "owner" }],
        modules: [{ owningAcademicUnitId: "module-owner" }],
      }),
      loading: ref(false),
      loadError: ref(null),
      ensureOverview: vi.fn(),
    }));
    const page = (await import("../../pages/operations/academic-structure.vue")).default;
    const wrapper = shallowMount(page);
    const view = wrapper.vm as unknown as {
      academicUnitForm: { academicUnitTypeId: string };
      selectedUnitType?: { levelOrder: number };
      deletedUnitColumns: { id?: string }[];
    };
    view.academicUnitForm.academicUnitTypeId = department.id;
    await flushPromises();
    expect(view.selectedUnitType?.levelOrder).toBe(2);
    expect(view.deletedUnitColumns.some((column) => column.id === "actions")).toBe(false);
    wrapper.unmount();
  });

  it.each(["restore", "permanent"] as const)(
    "confirms %s and refreshes both lists",
    async (action) => {
      const page = (await import("../../pages/operations/academic-structure.vue")).default;
      const wrapper = shallowMount(page);
      const view = wrapper.vm as any;
      const unit = { id: "old", name: "Old", version: 7 };
      confirmAction.mockResolvedValueOnce(false).mockResolvedValueOnce(true);
      await view.changeDeletedUnit(unit, action);
      expect(request).not.toHaveBeenCalled();
      await view.changeDeletedUnit(unit, action);
      expect(request).toHaveBeenCalledWith(`/api/academic/units/old/${action}`, {
        method: action === "restore" ? "POST" : "DELETE",
        query: { expectedVersion: 7 },
      });
      expect(readCount("academicUnits")).toBe(2);
      request.mockRejectedValueOnce(new Error("blocked"));
      confirmAction.mockResolvedValueOnce(true);
      await view.changeDeletedUnit(unit, action);
      expect(showError).toHaveBeenCalledOnce();
      wrapper.unmount();
    },
  );

  it.each([true, false])(
    "moves an academic unit without changing deletion state %s",
    async (deleted) => {
      const page = (await import("../../pages/operations/academic-structure.vue")).default;
      const wrapper = shallowMount(page);
      const view = wrapper.vm as any;
      view.editAcademicUnit({
        id: "department",
        code: "DEPT",
        deleted,
        parentId: "old",
        version: 3,
      });
      view.academicUnitForm.parentId = "new";
      await view.saveAcademicUnit();
      expect(request).toHaveBeenCalledWith(
        "/api/academic/units/department" + (deleted ? "/deleted" : ""),
        {
          method: "PUT",
          body: expect.objectContaining({ parentId: "new", expectedVersion: 3 }),
        },
      );
      wrapper.unmount();
    },
  );

  it.each([
    [0, 0, 0, true],
    [1, 1, 1, false],
    [2, 2, 2, true],
  ])(
    "previews %s child units, %s programmes and %s Modules before deletion",
    async (childUnits, programmes, modules, confirmed) => {
      const AcademicStructurePage = (await import("../../pages/operations/academic-structure.vue"))
        .default;
      const wrapper = shallowMount(AcademicStructurePage);
      const viewModel = wrapper.vm as unknown as {
        deleteAcademicUnit: (record: Pick<AcademicUnitSummary, "id" | "name">) => Promise<void>;
      };
      request.mockResolvedValueOnce({ childUnits, programmes, modules, revision: "reviewed" });
      confirmAction.mockResolvedValueOnce(confirmed);
      await viewModel.deleteAcademicUnit({ id: "faculty-1", name: "Test faculty" });
      expect(request).toHaveBeenNthCalledWith(1, "/api/academic/units/faculty-1/deletion-preview");
      expect(confirmAction).toHaveBeenCalledWith(
        expect.objectContaining({
          title: "Delete Test faculty?",
          text: expect.stringContaining(
            childUnits
              ? `${childUnits + programmes + modules} related records`
              : "No related records",
          ),
        }),
      );
      if (confirmed) {
        expect(request).toHaveBeenNthCalledWith(2, "/api/academic/units/faculty-1", {
          method: "DELETE",
          query: { expectedRevision: "reviewed" },
        });
        expect(readCount("academicUnits")).toBe(2);
      } else {
        expect(request).toHaveBeenCalledTimes(1);
      }
      wrapper.unmount();
    },
  );

  it("shows a stale preview error without refreshing or reporting success", async () => {
    const AcademicStructurePage = (await import("../../pages/operations/academic-structure.vue"))
      .default;
    const wrapper = shallowMount(AcademicStructurePage);
    const viewModel = wrapper.vm as unknown as {
      deleteAcademicUnit: (record: Pick<AcademicUnitSummary, "id" | "name">) => Promise<void>;
    };
    request.mockResolvedValueOnce({ childUnits: 0, programmes: 0, modules: 1, revision: "stale" });
    request.mockRejectedValueOnce(new Error("Deletion preview changed"));
    confirmAction.mockResolvedValueOnce(true);
    await viewModel.deleteAcademicUnit({ id: "faculty-1", name: "Test faculty" });
    expect(showError).toHaveBeenCalledWith(
      "Academic unit could not be deleted",
      "The hierarchy level changed elsewhere.",
    );
    expect(readCount("academicUnits")).toBe(1);
    expect(toastAdd).not.toHaveBeenCalled();
    wrapper.unmount();
  });

  it("prefills the selected level and sends an optimistic PUT update", async () => {
    const AcademicStructurePage = (await import("../../pages/operations/academic-structure.vue"))
      .default;
    const wrapper = shallowMount(AcademicStructurePage, {
      global: {
        stubs: {
          EmhareRecordDrawer: operationalStubs.EmhareRecordDrawer,
          UInput: operationalStubs.UInput,
          UFormField: operationalStubs.UFormField,
        },
      },
    });
    const viewModel = wrapper.vm as unknown as {
      unitTypeModalOpen: boolean;
      unitTypeForm: {
        id: string | null;
        code: string;
        name: string;
        levelOrder: number;
        leafAllowed: boolean;
        expectedVersion: number;
      };
      editUnitType: (record: AcademicUnitTypeSummary) => void;
      saveUnitType: () => Promise<void>;
    };

    viewModel.editUnitType(unitType);
    expect(viewModel.unitTypeModalOpen).toBe(true);
    expect(viewModel.unitTypeForm).toMatchObject({
      id: "unit-type-1",
      code: "FACULTY",
      name: "Faculty",
      levelOrder: 1,
      leafAllowed: false,
      expectedVersion: 4,
    });

    await nextTick();
    const codeInput = wrapper.get('#unit-type-form [data-label="Code"] input');
    expect(codeInput.attributes("disabled")).toBeUndefined();
    await codeInput.setValue(" FAC ");
    viewModel.unitTypeForm.name = "Academic Faculty";
    await viewModel.saveUnitType();
    await flushPromises();

    expect(request).toHaveBeenCalledWith("/api/academic/unit-types/unit-type-1", {
      method: "PUT",
      body: {
        code: "FAC",
        name: "Academic Faculty",
        leafAllowed: false,
        expectedVersion: 4,
      },
    });
    expect(readCount("academicUnits")).toBe(2);
    expect(viewModel.unitTypeModalOpen).toBe(false);
    expect(toastAdd).toHaveBeenCalledWith(
      expect.objectContaining({
        title: "Academic unit type updated",
        color: "success",
      }),
    );
  });

  it("resets stale edit state before creating the next hierarchy level", async () => {
    const AcademicStructurePage = (await import("../../pages/operations/academic-structure.vue"))
      .default;
    const wrapper = shallowMount(AcademicStructurePage);
    const viewModel = wrapper.vm as unknown as {
      unitTypeModalOpen: boolean;
      unitTypeForm: {
        id: string | null;
        code: string;
        name: string;
        levelOrder: number;
        leafAllowed: boolean;
        expectedVersion: number;
      };
      editUnitType: (record: AcademicUnitTypeSummary) => void;
      createUnitType: () => void;
      saveUnitType: () => Promise<void>;
    };

    viewModel.editUnitType(unitType);
    await flushPromises();
    viewModel.createUnitType();
    expect(viewModel.unitTypeForm).toMatchObject({
      id: null,
      code: "",
      name: "",
      levelOrder: 2,
      leafAllowed: false,
      expectedVersion: 0,
    });

    Object.assign(viewModel.unitTypeForm, {
      code: "INSTITUTE",
      name: "Institute",
      leafAllowed: true,
    });
    await viewModel.saveUnitType();
    await flushPromises();

    expect(request).toHaveBeenCalledWith("/api/academic/unit-types", {
      method: "POST",
      body: {
        code: "INSTITUTE",
        name: "Institute",
        levelOrder: 2,
        leafAllowed: true,
      },
    });
    expect(toastAdd).toHaveBeenCalledWith(
      expect.objectContaining({
        title: "Academic unit type created",
      }),
    );
  });

  it("keeps the edit drawer open and presents an API failure in SweetAlert", async () => {
    request.mockRejectedValueOnce(new Error("conflict"));
    const AcademicStructurePage = (await import("../../pages/operations/academic-structure.vue"))
      .default;
    const wrapper = shallowMount(AcademicStructurePage);
    const viewModel = wrapper.vm as unknown as {
      unitTypeModalOpen: boolean;
      editUnitType: (record: AcademicUnitTypeSummary) => void;
      saveUnitType: () => Promise<void>;
    };

    viewModel.editUnitType(unitType);
    await viewModel.saveUnitType();

    expect(viewModel.unitTypeModalOpen).toBe(true);
    expect(errorMessage).toHaveBeenCalledWith(expect.any(Error));
    expect(showError).toHaveBeenCalledWith(
      "Unit type could not be updated",
      "The hierarchy level changed elsewhere.",
    );
    expect(readCount("academicUnits")).toBe(1);
  });

  it("corrects an academic unit code independently of its legacy codes", async () => {
    const academicUnit: AcademicUnitSummary = {
      id: "unit-1",
      academicUnitTypeId: "unit-type-1",
      academicUnitTypeCode: "FACULTY",
      parentId: null,
      code: "SCI",
      name: "Faculty of Science",
      status: "ACTIVE",
      legacyFacultyCode: "SCI",
      legacyDepartmentCode: null,
      version: 2,
    };
    vi.stubGlobal("useAcademicSetup", () => ({
      overview: ref({ academicUnitTypes: [unitType], academicUnits: [academicUnit] }),
      loading: ref(false),
      loadError: ref(null),
      ensureOverview: vi.fn(async () => undefined),
    }));
    const AcademicStructurePage = (await import("../../pages/operations/academic-structure.vue"))
      .default;
    const wrapper = shallowMount(AcademicStructurePage, {
      global: {
        stubs: {
          EmhareRecordDrawer: operationalStubs.EmhareRecordDrawer,
          UInput: operationalStubs.UInput,
          UFormField: operationalStubs.UFormField,
        },
      },
    });
    const viewModel = wrapper.vm as unknown as {
      academicUnitModalOpen: boolean;
      academicUnitForm: Record<string, unknown> & { name: string };
      editAcademicUnit: (record: AcademicUnitSummary) => void;
      saveAcademicUnit: () => Promise<void>;
    };

    viewModel.editAcademicUnit(academicUnit);
    await nextTick();
    const codeInput = wrapper.get('#academic-unit-form [data-label="Code"] input');
    expect(codeInput.attributes("disabled")).toBeUndefined();
    await codeInput.setValue(" SCIT ");
    viewModel.academicUnitForm.name = "Faculty of Science and Technology";
    await viewModel.saveAcademicUnit();

    expect(request).toHaveBeenCalledWith("/api/academic/units/unit-1", {
      method: "PUT",
      body: {
        code: "SCIT",
        name: "Faculty of Science and Technology",
        legacyFacultyCode: "SCI",
        legacyDepartmentCode: null,
        expectedVersion: 2,
      },
    });
    expect(viewModel.academicUnitModalOpen).toBe(false);
    expect(toastAdd).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Academic unit updated" }),
    );
  });
});
