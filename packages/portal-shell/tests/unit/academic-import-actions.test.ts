import "../../../../tests/unit/support/academic-register";
// Author: Tinashe K
import { flushPromises, mount } from "@vue/test-utils";
import { ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import AcademicUnitActions from "../../components/domain/academic/EmhareAcademicUnitRecordActions.vue";
import OwnedCatalogueImport from "../../components/domain/academic/EmhareOwnedCatalogueImport.vue";
import { catalogueOwnerOptions } from "../../utils/academic-catalogue-owners";
import type { AcademicSetupOverview } from "../../types/academic";
import {
  operationalContext,
  operationalStubs,
  setField,
} from "../../../../tests/unit/support/operational-page";

const overview = ref<AcademicSetupOverview | null>();
const loadError = ref("");
const ensureOverview = vi.fn().mockResolvedValue(undefined);
const loadOverview = vi.fn().mockResolvedValue(undefined);
const permissions = new Set<string>();
const stubs = {
  ...operationalStubs,
  UButton: {
    props: ["label", "to", "disabled"],
    template: `<a v-if="to" :data-target="JSON.stringify(to)">{{ label }}</a>
      <button v-else :disabled="disabled">{{ label }}</button>`,
  },
};
function fixture(): AcademicSetupOverview {
  const unit = (
    id: string,
    parentId: string | null,
    academicUnitTypeId: string,
    status: "ACTIVE" | "INACTIVE" = "ACTIVE",
  ) => ({
    id,
    code: id,
    name: id,
    parentId,
    academicUnitTypeId,
    academicUnitTypeCode: academicUnitTypeId,
    status,
    legacyFacultyCode: null,
    legacyDepartmentCode: null,
    version: 0,
  });
  return {
    academicUnitTypes: [
      {
        id: "faculty",
        code: "FAC",
        name: "Faculty",
        levelOrder: 1,
        leafAllowed: true,
        status: "ACTIVE",
        version: 0,
      },
      {
        id: "department",
        code: "DEP",
        name: "Department",
        levelOrder: 2,
        leafAllowed: true,
        status: "ACTIVE",
        version: 0,
      },
      {
        id: "inactive-type",
        code: "OLD",
        name: "Old level",
        levelOrder: 3,
        leafAllowed: true,
        status: "INACTIVE",
        version: 0,
      },
    ],
    academicUnits: [
      unit("Faculty of Science", null, "faculty"),
      unit("Computing", "Faculty of Science", "department"),
      unit("Inactive department", "Faculty of Science", "department", "INACTIVE"),
      unit("Inactive level", null, "inactive-type"),
    ],
    modules: [],
    programmes: [],
    academicYears: [],
    academicPeriodTypes: [],
    academicPeriods: [],
    intakes: [],
    programmeLevels: [],
    programmeTypes: [],
  };
}
function namedTarget(wrapper: ReturnType<typeof mount>, label: string) {
  const link = wrapper.findAll("a").find((entry) => entry.text() === label);
  return link && JSON.parse(link.attributes("data-target")!);
}

beforeEach(() => {
  operationalContext();
  permissions.clear();
  vi.stubGlobal("useEmhareAuth", () => ({
    hasPermission: (permission: string) => permissions.has(permission),
  }));
  vi.stubGlobal("useAcademicSetup", () => ({
    overview,
    loadError,
    ensureOverview,
    loadOverview,
    loading: ref(false),
  }));
  overview.value = fixture();
  loadError.value = "";
});
afterEach(() => vi.unstubAllGlobals());

describe("contextual academic import actions", () => {
  it("offers only active units on active levels that allow catalogue ownership and have no children", () => {
    const academicSetup = fixture();
    academicSetup.academicUnitTypes.push({
      id: "nonleaf",
      code: "N",
      name: "Nonleaf",
      levelOrder: 2,
      leafAllowed: false,
      status: "ACTIVE",
      version: 0,
    });
    academicSetup.academicUnits.push({
      ...academicSetup.academicUnits[1]!,
      id: "Nonleaf",
      academicUnitTypeId: "nonleaf",
    });
    expect(catalogueOwnerOptions(academicSetup)).toEqual([
      { label: "Computing · Computing", value: "Computing" },
    ]);
    expect(catalogueOwnerOptions(null)).toEqual([]);
  });

  it("requires an explicit destination for register imports and keeps fixed scopes fixed", async () => {
    permissions.add("ACADEMIC_SETUP_PROGRAMME_CREATE");
    const wrapper = mount(OwnedCatalogueImport, {
      props: { dataset: "programmes", owners: catalogueOwnerOptions(overview.value!) },
      global: { stubs },
    });
    await wrapper.get("button").trigger("click");
    expect(namedTarget(wrapper, "Import by owner code")).toEqual({
      path: "/operations/catalogue-imports",
      query: { dataset: "programmes", byOwnerCode: "1", from: "programmes" },
    });
    expect(
      wrapper
        .findAll("button")
        .find((button) => button.text() === "Continue to import")
        ?.attributes(),
    ).toHaveProperty("disabled");
    await setField(wrapper, "Owning academic unit", "Computing");
    expect(namedTarget(wrapper, "Continue to import")).toEqual({
      path: "/operations/catalogue-imports",
      query: { dataset: "programmes", unitId: "Computing", from: "programmes" },
    });
    await wrapper.setProps({ unitId: "Computing" });
    await flushPromises();
    expect(namedTarget(wrapper, "Import by owner code")).toBeUndefined();
    expect(namedTarget(wrapper, "Import programmes")?.query.unitId).toBe("Computing");
    await wrapper.setProps({ unitId: "Inactive department" });
    await flushPromises();
    expect(wrapper.text()).toBe("");
    await wrapper.setProps({ unitId: "", owners: [] });
    await flushPromises();
    expect(wrapper.text()).toContain("No eligible academic units");
    await wrapper
      .findAll("button")
      .find((button) => button.text() === "Cancel")
      ?.trigger("click");
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
    await wrapper.setProps({ dataset: "modules" });
    expect(wrapper.text()).toBe("");
    wrapper.unmount();
  });

  it("offers owner-code mapping for Modules without broadening a fixed department", async () => {
    permissions.add("ACADEMIC_SETUP_MODULE_CREATE");
    const wrapper = mount(OwnedCatalogueImport, {
      props: { dataset: "modules", owners: catalogueOwnerOptions(overview.value!) },
      global: { stubs },
    });
    await wrapper.get("button").trigger("click");
    expect(namedTarget(wrapper, "Import by owner code")).toEqual({
      path: "/operations/catalogue-imports",
      query: { dataset: "modules", byOwnerCode: "1", from: "modules" },
    });
    await wrapper.get("a").trigger("click");
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
    await wrapper.setProps({ unitId: "Computing" });
    await flushPromises();
    expect(namedTarget(wrapper, "Import Modules")?.query.unitId).toBe("Computing");
    expect(namedTarget(wrapper, "Import by owner code")).toBeUndefined();
  });
  it("shows faculty actions, provides fixed department actions, and honors each permission", async () => {
    permissions.add("ACADEMIC_SETUP_UNIT_CREATE");
    permissions.add("ACADEMIC_SETUP_MODULE_CREATE");
    const wrapper = mount(AcademicUnitActions, {
      props: { unitId: "Faculty of Science" },
      global: { stubs },
    });
    await flushPromises();
    expect(namedTarget(wrapper, "View departments")?.query.unitId).toBe("Faculty of Science");
    expect(namedTarget(wrapper, "Import departments")?.query).toEqual({
      dataset: "units",
      unitId: "Faculty of Science",
      from: "unit-record",
    });
    expect(namedTarget(wrapper, "New Department")?.query.action).toBe("create-child");
    expect(namedTarget(wrapper, "Import Modules")).toBeUndefined();
    await wrapper.setProps({ unitId: "Computing" });
    await flushPromises();
    expect(namedTarget(wrapper, "Import Modules")?.query.unitId).toBe("Computing");
    expect(namedTarget(wrapper, "New Module")?.query).toEqual({
      unitId: "Computing",
      action: "create",
    });
    expect(namedTarget(wrapper, "Import programmes")).toBeUndefined();
    permissions.add("ACADEMIC_SETUP_PROGRAMME_CREATE");
    await wrapper.setProps({ unitId: "Inactive department" });
    await flushPromises();
    expect(wrapper.text()).toBe("");
    await wrapper.setProps({ unitId: "Computing" });
    await flushPromises();
    expect(namedTarget(wrapper, "Import programmes")?.query.dataset).toBe("programmes");
    expect(namedTarget(wrapper, "New programme")?.query.unitId).toBe("Computing");
    wrapper.unmount();
  });

  it("allows a read-only faculty view and can retry when the hierarchy fails to load", async () => {
    const wrapper = mount(AcademicUnitActions, {
      props: { unitId: "Faculty of Science" },
      global: { stubs },
    });
    await flushPromises();
    expect(namedTarget(wrapper, "View departments")).toBeDefined();
    expect(namedTarget(wrapper, "Import departments")).toBeUndefined();
    overview.value = null;
    loadError.value = "Network error";
    await wrapper.setProps({ unitId: "Computing" });
    await flushPromises();
    await wrapper.get("button").trigger("click");
    overview.value = fixture();
    loadError.value = "";
    await wrapper.get("button").trigger("click");
    await flushPromises();
    expect(wrapper.text()).not.toContain("Retry loading");
    wrapper.unmount();
  });
});

it("lists direct children and only the permitted catalogues belonging to the selected unit", async () => {
  const { default: Relations } =
    await import("../../components/domain/academic/EmhareAcademicUnitRelations.vue");
  const wrapper = mount(Relations, {
    props: { unitId: "Faculty of Science", canReadModules: true, canReadProgrammes: true },
    global: {
      stubs: {
        NuxtLink: { props: ["to"], template: '<a :href="to"><slot/></a>' },
        EmhareStatusPill: true,
        UTabs: {
          props: ["items"],
          template:
            '<section><div v-for="item in items" :key="item.value">{{item.label}} {{item.badge}}<slot name="content" :item="item"/></div></section>',
        },
        EmharePaginatedTable: {
          props: ["data"],
          template:
            '<p v-for="row in data"><slot name="name-cell" :row="{original:row}"/><slot name="status-cell" :row="{original:row}"/></p>',
        },
      },
    },
  });
  await flushPromises();
  expect(wrapper.text()).toContain("Child units 2");
  expect(wrapper.text()).toContain("Computing");
  expect(wrapper.text()).not.toContain("Modules");
  expect(wrapper.get("a").attributes("href")).toBe(
    "/operations/register-records/academic-units/Computing",
  );
  const example = {
    id: "PHYS",
    owningAcademicUnitId: "Computing",
    name: "Applied Physics",
    minimumDurationPeriods: 3,
    maximumDurationPeriods: 6,
  };
  overview.value!.programmes = [
    example,
    { ...example, owningAcademicUnitId: "Other", name: "Foreign" },
  ] as AcademicSetupOverview["programmes"];
  overview.value!.modules = [
    { ...example, name: "Optics" },
  ] as unknown as AcademicSetupOverview["modules"];
  await wrapper.setProps({ unitId: "Computing" });
  await flushPromises();
  expect(wrapper.text()).toContain("Programmes 1");
  expect(wrapper.get("a").attributes("href")).toBe("/operations/records/programmes/PHYS");
  expect(wrapper.text()).toContain("Modules 1");
  expect(wrapper.text()).toContain("Optics");
  expect(wrapper.text()).not.toContain("Foreign");
  await wrapper.setProps({ canReadProgrammes: false, canReadModules: false });
  await flushPromises();
  expect(wrapper.text()).toBe("");
  overview.value = null;
  await flushPromises();
  expect(wrapper.text()).toBe("");
});
