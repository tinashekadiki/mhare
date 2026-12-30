// Author: Tinashe K
import { compactRecordActionRoute } from "../../../../tests/unit/support/compact-record-action-route";
import { flushPromises, mount, type VueWrapper } from "@vue/test-utils";
import { defineComponent, ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import CorePage from "../../pages/operations/core.vue";
import {
  clickButton,
  operationalContext,
  operationalStubs,
  setField,
} from "../../../../tests/unit/support/operational-page";

const Register = defineComponent({
  props: ["title"],
  template: '<section><h2>{{ title }}</h2><slot name="actions"/><slot/></section>',
});
const Table = defineComponent({
  name: "GovernanceTable",
  props: ["rows", "columns", "state", "rowActions", "total"],
  emits: ["row-action", "update:state"],
  template:
    '<section class="register-table"><input aria-label="Search records" @input="$emit(\'update:state\', {...state, search:$event.target.value,page:1})"/><button @click="$emit(\'update:state\', {...state,sort:[{key:columns[0].key,direction:\'asc\'}]})">Sort ascending</button><button @click="$emit(\'update:state\', {...state,sort:[{key:columns[0].key,direction:\'desc\'}]})">Sort descending</button><span>{{ total }} records</span><article v-for="row in rows" :key="row.id"><span v-for="column in columns" :key="column.key"><slot :name="column.key+\'-cell\'" :row="row" :value="row[column.key]">{{ row[column.key] }}</slot></span><button v-for="action in rowActions" :key="action.id" @click="$emit(\'row-action\', {action,row})">{{ action.label }}</button></article></section>',
});
const Field = defineComponent({
  props: ["label", "name", "type", "modelValue", "items", "disabled", "readonly"],
  emits: ["update:modelValue"],
  components: {
    SelectControl: operationalStubs.USelect,
    InputControl: operationalStubs.UInput,
    CheckboxControl: operationalStubs.UCheckbox,
  },
  template:
    '<label class="field" :data-label="label">{{ label }}<SelectControl v-if="type===\'select\'||type===\'searchable-select\'" :model-value="modelValue" :items="items" :disabled="disabled" @update:model-value="$emit(\'update:modelValue\',$event)"/><CheckboxControl v-else-if="type===\'toggle\'" :model-value="modelValue" @update:model-value="$emit(\'update:modelValue\',$event)"/><InputControl v-else :model-value="modelValue" :readonly="readonly" :type="type===\'number\'?\'number\':\'text\'" @update:model-value="$emit(\'update:modelValue\',type===\'number\'?($event===\'\'?undefined:Number($event)):$event)"/></label>',
});
const Drawer = defineComponent({
  props: ["open", "title", "submitLabel", "submitDisabled", "busy"],
  emits: ["submit", "close", "update:open"],
  template:
    '<section v-if="open" role="dialog"><h2>{{ title }}</h2><slot/><button :disabled="submitDisabled" :aria-busy="busy" @click="$emit(\'submit\')">{{ submitLabel }}</button><button @click="$emit(\'close\');$emit(\'update:open\',false)">Cancel</button></section>',
});
let context: ReturnType<typeof operationalContext>;
let wrapper: VueWrapper;
const confirmAction = vi.fn(),
  showSuccess = vi.fn();
const role = {
  id: "role",
  code: "REGISTRY",
  name: "Registry",
  scope: "SYSTEM",
  systemManaged: false,
};
const permission = {
  id: "permission",
  code: "CORE_READ",
  name: "Read",
  category: "CORE",
  description: "Read core",
};
const country = {
  id: "country",
  iso2Code: "ZW",
  iso3Code: "ZWE",
  name: "Zimbabwe",
  nationalityName: "Zimbabwean",
};
const lookupSet = { id: "set", code: "TITLES", name: "Titles", description: "Managed titles" };
const value = {
  id: "value",
  lookupSetId: "set",
  code: "MR",
  name: "Mr",
  sortOrder: 0,
  active: true,
};
const subject = {
  id: "subject",
  code: "MAT",
  name: "Mathematics",
  subjectGroupCode: "SCIENCE",
  scienceSubject: true,
  mathematicsSubject: true,
  englishSubject: true,
  active: true,
  version: 4,
};
const grade = { id: "grade", grade: "A", points: 5, pass: true, sortOrder: 0, version: 3 };

beforeEach(() => {
  vi.stubGlobal("useRoute", () => ({ query: {} }));
  vi.stubGlobal("useCompactRegisterAction", () => ({ bind: vi.fn() }));
  vi.resetAllMocks();
  context = operationalContext();
  vi.stubGlobal("shallowRef", ref);
  vi.stubGlobal("useEmhareAuth", () => ({
    hasPermission: () => true,
    hasRole: () => true,
    syncCoreUser: vi.fn(),
  }));
  vi.stubGlobal("useAcademicSetup", () => ({
    overview: ref({
      academicUnits: [
        {
          id: "unit",
          code: "SCI",
          name: "Science",
          academicUnitTypeCode: "FACULTY",
          status: "ACTIVE",
        },
      ],
    }),
    ensureOverview: vi.fn(),
  }));
  vi.stubGlobal("useEmhareConfirm", () => ({
    confirmAction,
    showSuccess,
    showError: context.showError,
  }));
  confirmAction.mockResolvedValue(true);
  context.request.mockImplementation(async (path: string, options?: { method?: string }) => {
    if (options?.method) return {};
    if (path === "/api/core/institution-profile") return null;
    if (path === "/api/core/statistics")
      return { userCount: 1, roleCount: 1, permissionCount: 1, lookupSetCount: 1 };
    if (path.startsWith("/api/core/registers/users?"))
      return {
        items: [
          {
            id: "user",
            username: "registry",
            displayName: "Registry Officer",
            email: "registry@example.test",
            status: "ACTIVE",
          },
        ],
        totalElements: 26,
      };
    if (
      path.startsWith("/api/core/registers/roles?") ||
      path.startsWith("/api/core/lookups/roles?")
    ) {
      const academic = {
        ...role,
        id: "academic",
        code: "ACADEMIC",
        name: "Academic",
        scope: "ACADEMIC_UNIT",
      };
      const items = path.includes("search=Academic")
        ? [academic]
        : path.includes("direction=asc")
          ? [academic, role]
          : [role, academic];
      return { items, totalElements: items.length };
    }
    if (path.startsWith("/api/core/registers/permissions?"))
      return { items: [permission], totalElements: 1 };
    if (path.startsWith("/api/core/registers/countries?"))
      return { items: [country], totalElements: 1 };
    if (path.startsWith("/api/core/registers/lookupSets?"))
      return { items: [lookupSet], totalElements: 1 };
    if (path.startsWith("/api/core/registers/lookupValues?"))
      return {
        items: [value, { ...value, id: "inactive", code: "MRS", name: "Mrs", active: false }],
        totalElements: 2,
      };
    if (path.startsWith("/api/core/registers/roleGrants?"))
      return {
        items: [
          {
            id: "grant",
            roleId: "role",
            permissionId: "permission",
            permissionName: "Read",
            permissionCode: "CORE_READ",
            category: "CORE",
          },
        ],
        totalElements: 1,
      };
    if (path.startsWith("/api/core/registers/userAssignments?"))
      return {
        items: [
          {
            id: "assignment",
            roleId: "academic",
            roleName: "Academic",
            roleCode: "ACADEMIC",
            academicUnitId: "unit",
            startsAt: "2026-08-01",
          },
          {
            id: "expired",
            roleId: "role",
            roleName: "Registry",
            roleCode: "REGISTRY",
            startsAt: "2026-08-01",
            endsAt: "2026-08-20",
          },
        ],
        totalElements: 2,
      };
    if (path.startsWith("/api/admissions/registers/examBodies?"))
      return {
        items: [
          {
            id: "board",
            code: "BOARD",
            name: "Regional Board",
            countryId: "country",
            active: true,
            version: 3,
          },
        ],
        totalElements: 1,
      };
    if (path.startsWith("/api/admissions/registers/")) {
      const data = {
        oLevelSubjects: [
          subject,
          {
            ...subject,
            id: "inactive",
            scienceSubject: false,
            mathematicsSubject: false,
            englishSubject: false,
            active: false,
          },
        ],
        aLevelSubjects: [subject],
        oLevelGrades: [grade, { ...grade, id: "fail", grade: "U", points: null, pass: false }],
        aLevelGrades: [grade],
      };
      const items = path.includes("/grades?")
        ? path.includes("level=A_LEVEL")
          ? data.aLevelGrades
          : data.oLevelGrades
        : path.includes("level=A_LEVEL")
          ? data.aLevelSubjects
          : data.oLevelSubjects;
      return { items, totalElements: items.length };
    }
    return [];
  });
});
afterEach(() => {
  wrapper?.unmount();
  vi.unstubAllGlobals();
});
async function render() {
  wrapper = mount(CorePage, {
    global: {
      stubs: {
        ...operationalStubs,
        UDashboardToolbar: defineComponent({ template: '<nav><slot name="left"/></nav>' }),
        EmhareRegisterPanel: Register,
        EmhareDeletedRegisterPanel: {
          props: ["title", "rows"],
          template: "<div>{{title}} {{rows.length}}</div>",
        },
        EmhareRecordStatusSelect: true,
        EmhareDataTable: Table,
        EmhareRemoteSelect: defineComponent({
          name: "CoreUserSelect",
          props: ["resource", "modelValue"],
          emits: ["update:modelValue", "selected"],
          template:
            '<select :value="modelValue" @change="$emit(\'update:modelValue\',$event.target.value)"><option value="set">Titles</option><option value="role">Registry</option></select>',
        }),
        EmhareFormField: Field,
        EmhareRecordDrawer: Drawer,
        EmhareKpiCard: true,
        EmhareFormSection: Register,
        EmhareDescriptionList: true,
        USeparator: true,
        EmhareJourneyStepper: true,
      },
    },
  });
  await flushPromises();
}
async function navigate(tab: string, dataset?: string) {
  await clickButton(wrapper, tab);
  if (dataset) await clickButton(wrapper, dataset);
}
const datasets = [
  {
    tab: "Legacy access",
    dataset: "Roles",
    create: "Create role",
    path: "/api/core/roles",
    id: "role",
    fields: { Code: "TEST", Name: "Test role" },
  },
  {
    tab: "Legacy access",
    dataset: "Permissions",
    create: "Create permission",
    path: "/api/core/permissions",
    id: "permission",
    fields: { Code: "TEST", Name: "Test permission" },
  },
  {
    tab: "Reference Data",
    dataset: "Lookup sets",
    create: "Create lookup set",
    path: "/api/core/lookup-sets",
    id: "set",
    fields: { Code: "TEST", Name: "Test lookup" },
  },
  {
    tab: "Reference Data",
    dataset: "Lookup values",
    create: "Create country",
    path: "/api/core/countries",
    id: "country",
    fields: { ISO2: "ZA", ISO3: "ZAF", Name: "South Africa", Nationality: "South African" },
  },
  {
    tab: "Reference Data",
    dataset: "O Level subjects",
    create: "Create O Level subject",
    path: "/api/admissions/qualification-reference-data/subjects",
    id: "subject",
    fields: { "Subject code": "NEW", "Subject name": "New subject" },
  },
  {
    tab: "Reference Data",
    dataset: "A Level subjects",
    create: "Create A Level subject",
    path: "/api/admissions/qualification-reference-data/subjects",
    id: "subject",
    fields: { "Subject code": "NEW", "Subject name": "New subject" },
  },
  {
    tab: "Reference Data",
    dataset: "O Level grades",
    create: "Create O Level grade",
    path: "/api/admissions/qualification-reference-data/grades",
    id: "grade",
    fields: { Grade: "B" },
  },
  {
    tab: "Reference Data",
    dataset: "A Level grades",
    create: "Create A Level grade",
    path: "/api/admissions/qualification-reference-data/grades",
    id: "grade",
    fields: { Grade: "B" },
  },
];

// ADR-0023: classic roles and permissions are read-only; they are managed in Roles and access.
const editableDatasets = datasets.filter((scenario) => scenario.tab !== "Legacy access");

describe("Core reference and access governance", () => {
  it.each([
    [
      "countries",
      "",
      "/api/core/registers/countries?page=0&size=25&deleted=true",
      "Deleted countries",
    ],
    [
      "lookup-sets",
      "",
      "/api/core/registers/lookupSets?page=0&size=25&deleted=true",
      "Deleted lookup sets",
    ],
    [
      "lookup-values",
      "&lookupSetId=set",
      "/api/core/registers/lookupValues?page=0&size=25&deleted=true&lookupSetId=set",
      "Deleted lookup values",
    ],
  ])("opens deleted %s explicitly from a record", async (kind, scope, path, title) => {
    const priorUrl = window.location.href;
    window.history.replaceState(null, "", `?status=deleted&reference=${kind}${scope}`);
    try {
      await render();
      expect(context.request).toHaveBeenCalledWith(path);
      expect(wrapper.text()).toContain(title);
    } finally {
      window.history.replaceState(null, "", priorUrl);
    }
  });

  it.each(editableDatasets)(
    "creates $dataset through its public form and correct service boundary",
    async (scenario) => {
      await render();
      await navigate(scenario.tab, scenario.dataset);
      await clickButton(wrapper, scenario.create);
      expect(wrapper.get('[role="dialog"] button').attributes("disabled")).toBeDefined();
      for (const [label, text] of Object.entries(scenario.fields))
        await setField(wrapper, label, text);
      await clickButton(wrapper, "Save record");
      expect(context.request).toHaveBeenCalledWith(
        scenario.path,
        expect.objectContaining({ method: "POST", body: expect.any(Object) }),
      );
      expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
      expect(showSuccess).toHaveBeenCalled();
    },
  );
  it.each(editableDatasets)("edits $dataset without changing its identity", async (scenario) => {
    await render();
    await navigate(scenario.tab, scenario.dataset);
    await clickButton(wrapper, "Edit");
    expect(wrapper.get('[role="dialog"]').text()).toContain("Edit");
    await clickButton(wrapper, "Save record");
    const legacyUpsert = ["/api/core/countries", "/api/core/lookup-sets"].includes(scenario.path);
    expect(context.request).toHaveBeenCalledWith(
      legacyUpsert ? scenario.path : `${scenario.path}/${scenario.id}`,
      expect.objectContaining({ method: legacyUpsert ? "POST" : "PUT" }),
    );
  });
  it.each(editableDatasets)(
    "confirms soft deletion of $dataset and preserves qualification versions",
    async (scenario) => {
      await render();
      await navigate(scenario.tab, scenario.dataset);
      confirmAction.mockResolvedValueOnce(false);
      await clickButton(wrapper, "Delete");
      expect(context.request.mock.calls.some(([, options]) => options?.method === "DELETE")).toBe(
        false,
      );
      await clickButton(wrapper, "Delete");
      const version = scenario.path.endsWith("subjects")
        ? "?expectedVersion=4"
        : scenario.path.endsWith("grades")
          ? "?expectedVersion=3"
          : "";
      expect(context.request).toHaveBeenCalledWith(`${scenario.path}/${scenario.id}${version}`, {
        method: "DELETE",
      });
    },
  );
  it.each(editableDatasets)("resets $dataset forms when cancelled", async (scenario) => {
    await render();
    await navigate(scenario.tab, scenario.dataset);
    await clickButton(wrapper, "Edit");
    await clickButton(wrapper, "Cancel");
    await clickButton(wrapper, scenario.create);
    const firstLabel = Object.keys(scenario.fields)[0];
    expect(
      (
        wrapper.get(`[role="dialog"] [data-label="${firstLabel}"] input`)
          .element as HTMLInputElement
      ).value,
    ).toBe("");
  });
  it("creates an examination body and deactivates an existing body with its current version", async () => {
    await render();
    await navigate("Reference Data", "Examination bodies");
    expect(wrapper.text()).toContain("Regional Board");
    await clickButton(wrapper, "Create examination body");
    expect(wrapper.get('[role="dialog"] button').attributes("disabled")).toBeDefined();
    await setField(wrapper, "Code", "NEW");
    await setField(wrapper, "Name", "New Board");
    await clickButton(wrapper, "Save record");
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/qualification-reference-data/exam-bodies",
      {
        method: "POST",
        body: { code: "NEW", name: "New Board", countryId: null, active: true, expectedVersion: 0 },
      },
    );
    await clickButton(wrapper, "Edit");
    await setField(wrapper, "Active", false);
    await clickButton(wrapper, "Save record");
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/qualification-reference-data/exam-bodies/board",
      {
        method: "PUT",
        body: {
          code: "BOARD",
          name: "Regional Board",
          countryId: "country",
          active: false,
          expectedVersion: 3,
        },
      },
    );
  });

  it("maintains selected lookup values and their active flags", async () => {
    await render();
    await navigate("Reference Data", "Lookup values");
    await setField(wrapper, "Lookup set", "set");
    expect(wrapper.text()).toContain("Inactive");
    await clickButton(wrapper, "Create lookup value");
    await setField(wrapper, "Code", "DR");
    await setField(wrapper, "Name", "Doctor");
    await setField(wrapper, "Sort order", "2");
    await setField(wrapper, "Active", false);
    await clickButton(wrapper, "Save record");
    expect(context.request).toHaveBeenCalledWith("/api/core/lookup-sets/set/values", {
      method: "POST",
      body: expect.objectContaining({ code: "DR", name: "Doctor", sortOrder: 2, active: false }),
    });
    await clickButton(wrapper, "Edit");
    await clickButton(wrapper, "Save record");
    await clickButton(wrapper, "Delete");
    expect(context.request).toHaveBeenCalledWith("/api/core/lookup-values/value", {
      method: "DELETE",
    });
  });
  it("shows classic roles and permissions read-only, pointing to Roles and access", async () => {
    await render();
    await navigate("Legacy access", "Roles");
    expect(wrapper.text()).toContain("Legacy access records");
    expect(wrapper.text()).not.toContain("Create role");
    expect(wrapper.text()).not.toContain("Edit");
    await navigate("Legacy access", "Role grants");
    expect(wrapper.text()).not.toContain("Grant permission");
  });
  it("filters and sorts displayed records while retaining the matching total", async () => {
    await render();
    await navigate("Legacy access", "Roles");
    await clickButton(wrapper, "Sort ascending");
    expect(wrapper.findAll(".register-table article")[0]!.text()).toContain("ACADEMIC");
    await clickButton(wrapper, "Sort descending");
    expect(wrapper.findAll(".register-table article")[0]!.text()).toContain("REGISTRY");
    await wrapper.get('[aria-label="Search records"]').setValue(" Academic ");
    await new Promise((resolve) => setTimeout(resolve, 300));
    expect(context.request).toHaveBeenCalledWith(
      "/api/core/registers/roles?page=0&size=25&search=Academic&sort=name&direction=desc",
    );
    expect(wrapper.text()).toContain("1 records");
    expect(wrapper.findAll(".register-table article")).toHaveLength(1);
  });
  it("keeps a failed save open and reports backend errors", async () => {
    await render();
    await navigate(editableDatasets[0]!.tab, editableDatasets[0]!.dataset);
    await clickButton(wrapper, "Edit");
    context.request.mockRejectedValueOnce(new Error("Version conflict"));
    await clickButton(wrapper, "Save record");
    expect(context.showError).toHaveBeenCalledWith("Save failed", "Version conflict");
    expect(wrapper.find('[role="dialog"]').exists()).toBe(true);
  });
});

it.each([
  ["platform-users", "user"],
  ["countries", "country"],
  ["lookup-sets", "set"],
  ["lookup-values", "value"],
])("opens the existing editor from Compact for %s", async (kind, id) => {
  const route = compactRecordActionRoute(kind!, id!, kind === "lookup-values" ? "set" : undefined);
  await render();
  expect(wrapper.find('[role="dialog"]').exists()).toBe(true);
  expect(route.query).not.toHaveProperty("recordAction");
});

it("searches and sorts the server user register across every page", async () => {
  await render();
  await navigate("Users");
  expect(context.request).toHaveBeenCalledWith("/api/core/registers/users?page=0&size=25");
  expect(wrapper.text()).toContain("26 records");
  await clickButton(wrapper, "Sort descending");
  expect(context.request).toHaveBeenCalledWith(
    "/api/core/registers/users?page=0&size=25&sort=displayName&direction=desc",
  );
  await wrapper.get('[aria-label="Search records"]').setValue("registry");
  await new Promise((resolve) => setTimeout(resolve, 300));
  expect(context.request).toHaveBeenCalledWith(
    "/api/core/registers/users?page=0&size=25&search=registry&sort=displayName&direction=desc",
  );
});

it("filters remotely and moves back to a valid page when a user's last row disappears", async () => {
  await render();
  await navigate("Users");
  const table = wrapper.getComponent(Table);
  table.vm.$emit("update:state", {
    page: 2,
    pageSize: 25,
    filters: [{ key: "status", value: "ACTIVE" }],
  });
  await new Promise((resolve) => setTimeout(resolve, 300));
  expect(context.request).toHaveBeenCalledWith(
    "/api/core/registers/users?page=1&size=25&filter.status=ACTIVE",
  );
  expect(wrapper.text()).toContain("Registry Officer");
  context.request.mockResolvedValueOnce({ items: [], totalElements: 24 });
  table.vm.$emit("update:state", {
    page: 2,
    pageSize: 25,
    filters: [{ key: "status", value: "ACTIVE" }],
  });
  await flushPromises();
  expect(context.request).toHaveBeenLastCalledWith(
    "/api/core/registers/users?page=0&size=25&filter.status=ACTIVE",
  );
  expect(wrapper.text()).toContain("Registry Officer");
});

it.each([false, true])("discards old user page responses, rejection=%s", async (reject) => {
  await render();
  await navigate("Users");
  let finish!: () => void;
  context.request.mockImplementationOnce(
    () =>
      new Promise((resolve, fail) => {
        finish = () =>
          reject ? fail(new Error("Stale request")) : resolve({ items: [], totalElements: 0 });
      }),
  );
  await clickButton(wrapper, "Sort ascending");
  await clickButton(wrapper, "Sort descending");
  finish();
  await flushPromises();
  expect(wrapper.text()).toContain("26 records");
  expect(context.showError).not.toHaveBeenCalled();
});

it("reads assignments only after selection, clearing stale users and reporting errors", async () => {
  await render();
  await navigate("Legacy access", "User assignments");
  expect(context.request).not.toHaveBeenCalledWith(
    expect.stringContaining("/api/core/registers/users"),
  );
  const select = wrapper.getComponent({ name: "CoreUserSelect" });
  expect(select.props("resource")).toBe("users");
  select.vm.$emit("update:modelValue", "user");
  select.vm.$emit("selected", { code: "Selected Officer" });
  await flushPromises();
  expect(context.request).toHaveBeenCalledWith(
    "/api/core/registers/userAssignments?page=0&size=25&userId=user",
  );
  expect(wrapper.text()).toContain("User assignments · Selected Officer");
  expect(wrapper.text()).toContain("2 records");
  select.vm.$emit("update:modelValue", "");
  await flushPromises();
  expect(wrapper.text()).toContain("0 records");
  context.request.mockRejectedValueOnce(new Error("Unavailable"));
  select.vm.$emit("update:modelValue", "second");
  await flushPromises();
  expect(context.showError).toHaveBeenCalledWith("Assignments unavailable", "Unavailable");
});

it("reports an unavailable targeted Compact record without selecting another user", async () => {
  compactRecordActionRoute("platform-users", "missing");
  const original = context.request.getMockImplementation()!;
  context.request.mockImplementation((path, ...args) =>
    path.includes("id=missing") ? Promise.reject(new Error("Missing")) : original(path, ...args),
  );
  await render();
  expect(context.showError).toHaveBeenCalledWith("User unavailable", "Missing");
  expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
});

it("opens country records beyond page one by ID", async () => {
  const original = context.request.getMockImplementation()!;
  context.request.mockImplementation(async (path: string, ...args: any[]) => {
    if (path.startsWith("/api/core/registers/countries?"))
      return path.includes("id=country")
        ? { items: [country], totalElements: 1 }
        : { items: [], totalElements: 28 };
    return original(path, ...args);
  });
  compactRecordActionRoute("countries", "country");
  await render();
  expect(wrapper.find('[role="dialog"]').exists()).toBe(true);
  expect(context.request).toHaveBeenCalledWith(
    "/api/core/registers/countries?page=0&size=1&id=country",
  );
});

it("loads archived countries using a bounded query, including subsequent sorted pages", async () => {
  await render();
  const vm = wrapper.vm as unknown as Record<string, any>;
  vm.activeTab = "reference";
  vm.activeReferenceDataset = "lookup-values";
  vm.selectedLookupSetId = vm.countryReferenceSelectionId;
  await flushPromises();
  let release!: (value: unknown) => void;
  context.request.mockImplementationOnce(
    () =>
      new Promise((resolve) => {
        release = resolve;
      }),
  );
  vm.referenceStatus = "deleted";
  await flushPromises();
  vm.activeReferenceDataset = "lookup-sets";
  await flushPromises();
  release({ items: [country], totalElements: 28 });
  await flushPromises();
  expect(vm.archiveTotal).toBe(1);
  const result = await vm.archivePage(1, 10, {
    sort: "code",
    direction: "desc",
    "filter.name": "Titles",
  });
  expect(result.items).toEqual([{ ...lookupSet, deleted: true }]);
  expect(context.request).toHaveBeenCalledWith(
    "/api/core/registers/lookupSets?page=1&size=10&deleted=true&sort=code&direction=desc&filter.name=Titles",
  );
});

it("hydrates off-page lookup sets and clears an unknown selection", async () => {
  await render();
  await navigate("Reference Data", "Lookup values");
  const vm = wrapper.vm as unknown as Record<string, any>;
  const picker = wrapper.getComponent({ name: "CoreUserSelect" });
  const selected = { ...lookupSet, id: "other", name: "Other titles" };
  picker.vm.$emit("update:modelValue", "other");
  picker.vm.$emit("selected", selected);
  await flushPromises();
  expect(vm.selectedLookupSet).toEqual(selected);
  vm.selectedLookupSetId = "missing";
  expect(vm.selectedLookupSet).toBeFalsy();
  vm.openDrawer("lookup-value");
  await flushPromises();
  const selectors = wrapper.findAllComponents({ name: "CoreUserSelect" });
  selectors.at(-1)!.vm.$emit("update:modelValue", "other");
  selectors.at(-1)!.vm.$emit("selected", selected);
  await flushPromises();
  expect(vm.selectedLookupSet.id).toBe("other");
});

const publishedVersion = {
  status: "PUBLISHED",
  scopeSlots: [{ slotKey: "institution", scopeType: "INSTITUTION", required: true }],
  grants: [{ capabilityCode: "ADMISSIONS_REVIEW", scopeSlotKey: "institution" }],
};
it("uses the published definition for each new role, including its named academic units", async () => {
  const navigateTo = vi.fn();
  vi.stubGlobal("navigateTo", navigateTo);
  await render();
  const vm = wrapper.vm as any;
  vm.manageUserRoles({ id: "user" });
  expect(navigateTo).toHaveBeenCalledWith({
    path: "/operations/authorization",
    query: { tab: "assignments", userId: "user" },
  });
  vm.createUser();
  const draft = vm.userAccessDrafts[0];
  const version = {
    ...publishedVersion,
    scopeSlots: [
      ...publishedVersion.scopeSlots,
      { slotKey: "faculty", scopeType: "ACADEMIC_UNIT", required: true },
    ],
  };
  context.request.mockResolvedValueOnce({ items: [version] });
  await vm.updateUserProvisioningRole(draft, role);
  expect(vm.userAccessStepComplete()).toBe(false);
  vm.selectProvisioningUnit(draft, "faculty", { id: "unit-1", name: "Faculty of Science" });
  vm.selectProvisioningUnit(draft, "faculty", undefined);
  expect(vm.userAccessStepComplete()).toBe(false);
  vm.selectProvisioningUnit(draft, "faculty", { id: "unit-1", name: "Faculty of Science" });
  expect(vm.userAccessStepComplete()).toBe(true);
  vm.addUserAccessDraft();
  const other = vm.userAccessDrafts[1];
  context.request.mockResolvedValueOnce({ items: [version] });
  await vm.updateUserProvisioningRole(other, role);
  other.bindings.faculty = "unit-1";
  expect(vm.userAccessStepComplete()).toBe(false);
  other.bindings.faculty = "unit-2";
  expect(vm.userAccessStepComplete()).toBe(true);
  vm.removeUserAccessDraft(other.key);
  vm.userForm.email = "Officer@example.test";
  vm.userForm.displayName = "Faculty Officer";
  vm.userProvisioningStep = "review";
  await flushPromises();
  expect(wrapper.text()).toContain("Review account and roles");
  expect(wrapper.text()).toContain("Faculty of Science");
  context.request.mockResolvedValueOnce({
    roleAssignments: [{ status: "PENDING_APPROVAL" }],
    keycloakIdentityCreated: true,
    user: { email: "officer@example.test" },
    temporaryPassword: "test-only",
  });
  await vm.saveUser();
  expect(context.request).toHaveBeenCalledWith(
    "/api/core/users/provisioned-access",
    expect.objectContaining({
      body: expect.objectContaining({
        roleAssignments: [
          { roleId: role.id, scopeBindings: { institution: "INSTITUTION", faculty: "unit-1" } },
        ],
      }),
    }),
  );
});
it("ignores late versions and rejects withdrawn roles", async () => {
  await render();
  const vm = wrapper.vm as any;
  vm.createUser();
  const draft = vm.userAccessDrafts[0];
  let resolve!: (value: unknown) => void;
  context.request.mockReturnValueOnce(
    new Promise((done) => {
      resolve = done;
    }),
  );
  const old = vm.updateUserProvisioningRole(draft, role);
  await vm.updateUserProvisioningRole(draft, undefined);
  resolve({ items: [publishedVersion] });
  await old;
  expect(draft.version).toBeUndefined();
  context.request.mockResolvedValueOnce({ items: [] });
  await vm.updateUserProvisioningRole(draft, role);
  expect(context.showError).toHaveBeenCalledWith("Role unavailable", expect.any(String));
  expect(vm.userAccessStepComplete()).toBe(false);
});

it("refreshes each affected scoped register after access mutations", async () => {
  await render();
  const vm = wrapper.vm as unknown as Record<string, any>;
  vm.openDrawer("grant");
  await flushPromises();
  const [roles, permissions] = wrapper.findAllComponents({ name: "CoreUserSelect" });
  roles!.vm.$emit("update:modelValue", role.id);
  roles!.vm.$emit("selected", role);
  permissions!.vm.$emit("update:modelValue", permission.id);
  await flushPromises();
  await vm.grantPermission();
  await vm.revokePermission({ permissionName: "Read", permissionId: "permission", roleId: "role" });
  expect(context.request).toHaveBeenCalledWith(
    "/api/core/registers/roleGrants?page=0&size=25&roleId=role",
  );
});

it("does not open a task no longer returned by the scoped lookup", async () => {
  await render();
  const vm = wrapper.vm as unknown as Record<string, any>;
  context.request.mockResolvedValueOnce({ items: [], totalElements: 0 });
  await vm.openWorkflowTask({ id: "missing" });
  expect(context.showError).toHaveBeenCalledWith(
    "Task unavailable",
    "This task is no longer available.",
  );
  expect(vm.drawerOpen).toBe(false);
});

it("reports an unavailable country without displaying an unrelated record", async () => {
  const original = context.request.getMockImplementation()!;
  context.request.mockImplementation(async (path: string, ...args: any[]) => {
    if (path.includes("id=missing")) throw Error("Removed");
    return original(path, ...args);
  });
  compactRecordActionRoute("countries", "missing");
  await render();
  expect(context.showError).toHaveBeenCalledWith("Record unavailable", "Removed");
});

it("resolves off-page role and country selections by ID and clears a role grant scope", async () => {
  await render();
  const vm = wrapper.vm as unknown as Record<string, any>;
  vm.openDrawer("profile");
  await flushPromises();
  const countrySelect = wrapper.getComponent({ name: "CoreUserSelect" });
  countrySelect.vm.$emit("update:modelValue", "ZA");
  expect(vm.profileForm.countryCode).toBe("ZA");
  vm.drawerOpen = false;
  await navigate("Legacy access", "Role grants");
  const selector = wrapper.getComponent({ name: "CoreUserSelect" });
  selector.vm.$emit("update:modelValue", "remote");
  selector.vm.$emit("selected", { ...role, id: "remote" });
  await flushPromises();
  expect(vm.selectedRole.id).toBe("remote");
  expect(vm.grantTable.total).toBe(1);
  context.request.mockClear();
  selector.vm.$emit("update:modelValue", "");
  selector.vm.$emit("selected", undefined);
  await flushPromises();
  expect(vm.grantTable.total).toBe(0);
  expect(context.request).not.toHaveBeenCalled();
});

it("drives the user access step through the remote role picker", async () => {
  await render();
  const vm = wrapper.vm as unknown as Record<string, any>;
  vm.createUser();
  vm.userProvisioningStep = "access";
  await flushPromises();
  const select = wrapper.getComponent({ name: "CoreUserSelect" });
  expect(select.props("resource")).toBe("governedRoles");
  expect((select.vm.$attrs["format-label"] as (role: unknown) => string)(role)).toBe(
    role.name + " · " + role.code,
  );
  context.request.mockResolvedValueOnce({ items: [publishedVersion] });
  select.vm.$emit("selected", role);
  await flushPromises();
  expect(vm.userAccessStepComplete()).toBe(true);
  expect(context.request).toHaveBeenCalledWith(
    expect.stringContaining("/api/core/registers/governedRoleVersions?"),
  );
  select.vm.$emit("selected", undefined);
  await flushPromises();
  expect(vm.userAccessStepComplete()).toBe(false);
});

it("discards stale targeted country responses when another action replaces the first", async () => {
  const original = context.request.getMockImplementation()!;
  let resolveFirst!: (value: unknown) => void;
  context.request.mockImplementation(async (path: string, ...args: any[]) => {
    if (path.includes("id=first"))
      return new Promise((resolve) => {
        resolveFirst = resolve;
      });
    if (path.includes("id=second"))
      return { items: [{ ...country, id: "second", name: "Replacement" }], totalElements: 1 };
    return original(path, ...args);
  });
  const route = compactRecordActionRoute("countries", "first");
  await render();
  route.query.recordId = "second";
  await flushPromises();
  resolveFirst({ items: [{ ...country, id: "first", name: "Superseded" }], totalElements: 1 });
  await flushPromises();
  const vm = wrapper.vm as unknown as Record<string, any>;
  expect(vm.compactCountries.records().some((item: { id: string }) => item.id === "second")).toBe(
    true,
  );
  expect(vm.compactCountries.records().some((item: { id: string }) => item.id === "first")).toBe(
    false,
  );
});

it("does not send an unscoped lookup-value ID request", async () => {
  compactRecordActionRoute("lookup-values", "unknown");
  await render();
  expect(context.request).not.toHaveBeenCalledWith(expect.stringContaining("id=unknown"));
  expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
});

it("reviews self-service and faculty scopes and reports existing accounts with active access", async () => {
  vi.stubGlobal("useRoute", () => ({ query: { tab: "users" } }));
  await render();
  const vm = wrapper.vm as any;
  expect(vm.activeTab).toBe("users");
  const navigate = vi.fn();
  vi.stubGlobal("navigateTo", navigate);
  wrapper
    .getComponent(Table)
    .vm.$emit("row-action", { action: { id: "access" }, row: { id: "clerk" } });
  expect(navigate).toHaveBeenCalledWith({
    path: "/operations/authorization",
    query: { tab: "assignments", userId: "clerk" },
  });
  vm.createUser();
  vm.userProvisioningStep = "access";
  vm.addUserAccessDraft();
  const [first, second] = vm.userAccessDrafts;
  const version = {
    ...publishedVersion,
    scopeSlots: [
      { slotKey: "faculty", description: "Faculty", scopeType: "ACADEMIC_UNIT", required: true },
      { slotKey: "owner", scopeType: "SELF", required: true },
    ],
    grants: [
      { capabilityCode: "READ", capabilityName: "Read", scopeSlotKey: "faculty" },
      { capabilityCode: "MY_PROFILE", scopeSlotKey: "owner" },
    ],
  };
  for (const draft of [first, second]) {
    context.request.mockResolvedValueOnce({ items: [version] });
    await vm.updateUserProvisioningRole(draft, role);
  }
  await flushPromises();
  expect(wrapper.text()).toContain("This role and scope are already selected.");
  const faculties = wrapper
    .findAllComponents({ name: "CoreUserSelect" })
    .filter((item) => item.props("resource") === "academicUnits");
  faculties[0]!.vm.$emit("selected", { id: "arts", name: "Faculty of Arts" });
  faculties[1]!.vm.$emit("selected", { id: "science", name: "Faculty of Science" });
  await flushPromises();
  expect(vm.userAccessStepComplete()).toBe(true);
  vm.userProvisioningStep = "review";
  await flushPromises();
  expect(wrapper.text()).toContain("Faculty of Arts");
  expect(wrapper.text()).toContain("Own records");
  vm.userProvisioningStep = "access";
  second.version = { ...version, grants: [] };
  await flushPromises();
  expect(wrapper.text()).toContain("This role has no permissions");
  vm.removeUserAccessDraft(second.key);
  context.request.mockResolvedValueOnce({
    roleAssignments: [{ status: "ACTIVE" }],
    keycloakIdentityCreated: false,
  });
  await vm.saveUser();
  expect(showSuccess).toHaveBeenCalledWith("User access linked", "The requested roles are active.");
});

it("keeps user administration separate from the authority to grant access", async () => {
  vi.stubGlobal("useEmhareAuth", () => ({
    hasPermission: (code: string) => code === "CORE_USER_MANAGE",
    hasRole: () => false,
  }));
  await render();
  const vm = wrapper.vm as any;
  expect(vm.canAssignRoles).toBe(false);
  expect(wrapper.text()).not.toContain("Create user");
  vm.editUser({ id: "user", email: "user@example.test", displayName: "User", status: "ACTIVE" });
  await flushPromises();
  expect(wrapper.find('button[aria-label="Manage roles"]').exists()).toBe(false);
});
