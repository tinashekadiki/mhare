<script setup lang="ts">
import EmhareTableReport from "@emhare/portal-shell/components/reports/EmhareTableReport.vue";
import {
  defaultBindings,
  missingUnit,
  publishedRoleLabel,
  sameBindings,
} from "@emhare/portal-shell/utils/role-assignment";
import { registerRecordsById } from "@emhare/portal-shell/utils/register-page";
import EmhareColumnHeader from "@emhare/portal-shell/components/tables/EmhareColumnHeader.vue";
import {
  columnParameters,
  columnSize,
  nextColumnFilters,
  nextColumnSort,
  type ColumnQuery,
} from "@emhare/portal-shell/utils/table-records";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";

// Author: Tinashe K
definePageMeta({ layout: "dashboard" });

type ScopeType = "INSTITUTION" | "ACADEMIC_UNIT" | "SELF";
type PrincipalType = "USER" | "GROUP";
type VersionPolicy = "FLOATING" | "PINNED";
type Capability = {
  id: string;
  code: string;
  serviceCode: string;
  name: string;
  description: string;
  riskLevel: string;
  allowedScopeTypes: ScopeType[];
  groups?: PermissionGroup[];
  manifestVersion: string;
  assignable: boolean;
};
type PermissionGroup = { code: string; name: string };
type ScopeSlot = {
  id?: string;
  slotKey: string;
  scopeType: ScopeType;
  required: boolean;
  description?: string;
};
type CapabilityGrant = {
  id?: string;
  capabilityCode: string;
  capabilityName?: string;
  serviceCode?: string;
  scopeSlotKey: string;
};
type RoleVersion = {
  id: string;
  versionNumber: number;
  status: string;
  changeSummary: string;
  submittedByUserId?: string;
  approvedByUserId?: string;
  publishedAt?: string;
  definitionChecksum?: string;
  scopeSlots: ScopeSlot[];
  grants: CapabilityGrant[];
};
type RoleBundle = {
  id: string;
  code: string;
  name: string;
  description?: string;
  status: string;
  systemManaged: boolean;
  permissionCount?: number;
  userCount?: number;
  currentPublishedVersionId?: string;
  versions?: RoleVersion[]; // During a rolling release, older Core workers embed versions.
};
type Assignment = {
  roleBundleId: string;
  id: string;
  principalType: PrincipalType;
  principalReference: string;
  roleCode: string;
  roleName: string;
  versionPolicy: VersionPolicy;
  scopeBindings: Record<string, string>;
  startsAt: string;
  endsAt?: string;
  status: string;
};
type Approval = {
  id: string;
  targetType: string;
  targetId: string;
  actionCode: string;
  status: string;
  requestedByUserId: string;
  requestedAt: string;
  requestSnapshot: Record<string, unknown>;
};
type SyncEvent = {
  id: string;
  aggregateType: string;
  aggregateId: string;
  actionCode: string;
  status: string;
  attemptCount: number;
  nextAttemptAt?: string;
  lastError?: string;
};
type CapabilityManifest = {
  serviceCode: string;
  manifestVersion: string;
  capabilities: Array<{
    code: string;
    name: string;
    description: string;
    riskLevel: string;
    allowedScopeTypes: string[];
  }>;
};

const api = useEmhareApi();
const auth = useEmhareAuth();

const { confirmAction, showError, showSuccess } = useEmhareConfirm();
const activeDataset = ref("roles");
const loading = ref(false);
const saving = ref(false);
const operatingId = ref<string | null>(null);
const roleDrawerOpen = ref(false);
const editingRoleBundleId = ref<string | null>(null);
const capabilities = ref<Capability[]>([]);
const roles = ref<RoleBundle[]>([]);

const assignments = ref<Assignment[]>([]);
const approvals = ref<Approval[]>([]);
const syncEvents = ref<SyncEvent[]>([]);

const roleForm = reactive({
  code: "",
  name: "",
  description: "",
  changeSummary: "",
  scopeSlots: [] as ScopeSlot[],
  grants: [] as CapabilityGrant[],
});
const assignmentForm = reactive({
  groupPath: "",
  roleBundleId: "",
  versionPolicy: "FLOATING" as VersionPolicy,
  roleVersionId: "",
  startsAt: "",
  endsAt: "",
  scopeBindings: {} as Record<string, string>,
});

const canManageRoles = computed(() => auth.hasPermission("CORE_AUTHORIZATION_ROLE_MANAGE"));
const canAssign = computed(() => auth.hasPermission("CORE_AUTHORIZATION_ASSIGN"));
const canApprove = computed(() => auth.hasPermission("CORE_AUTHORIZATION_APPROVE"));
const canSync = computed(() => auth.hasPermission("CORE_AUTHORIZATION_SYNC"));
const canViewRoles = computed(() => canManageRoles.value || canAssign.value);
const canViewCapabilities = computed(
  () => canManageRoles.value || canAssign.value || canSync.value,
);
const datasets = computed(() =>
  [
    canViewRoles.value ? { label: "Roles", value: "roles", icon: "i-lucide-layers-3" } : null,
    canAssign.value
      ? {
          label: "Group assignments",
          value: "assignments",
          icon: "i-lucide-user-round-cog",
        }
      : null,
    canApprove.value
      ? {
          label: "Approvals",
          value: "approvals",
          icon: "i-lucide-stamp",
          badge: approvalRegister.total,
        }
      : null,
    canSync.value
      ? {
          label: "Keycloak sync",
          value: "sync",
          icon: "i-lucide-refresh-cw",
        }
      : null,
    canViewCapabilities.value
      ? {
          label: "Permission catalogue",
          value: "capabilities",
          icon: "i-lucide-package-search",
        }
      : null,
  ].filter((dataset) => dataset !== null),
);
const primaryTabs = computed(() =>
  datasets.value.filter((item) => ["roles", "approvals"].includes(item.value)),
);
const settingsTabs = computed(() =>
  datasets.value.filter((item) => !primaryTabs.value.includes(item)),
);
const inSettings = computed(() =>
  settingsTabs.value.some((item) => item.value === activeDataset.value),
);
function switchWorkspace() {
  const first = (inSettings.value ? primaryTabs.value : settingsTabs.value)[0];
  if (first) activeDataset.value = first.value;
}
const selectedRole = ref<RoleBundle>();
const selectedAssignmentVersion = ref<RoleVersion>();
const assignmentVersionId = computed(() =>
  assignmentForm.versionPolicy === "PINNED"
    ? assignmentForm.roleVersionId
    : selectedRole.value?.currentPublishedVersionId,
);
async function readVersion(role: RoleBundle, versionId?: string, published = false) {
  if (role.versions?.length) {
    const selected = versionId
      ? role.versions.find((item) => item.id === versionId)
      : role.versions[0];
    return !published || selected?.status === "PUBLISHED" ? selected : undefined;
  }
  const params = new URLSearchParams({ page: "0", size: "1", roleId: role.id });
  if (versionId) params.set("ids", versionId);
  else params.set("detail", "true");
  if (published) params.set("published", "true");
  const result = await api.request<AccessPage<RoleVersion>>(
    `/api/core/registers/governedRoleVersions?${params}`,
  );
  return result.items[0];
}
const scopeTypeItems = [
  { label: "Institution-wide", value: "INSTITUTION" },
  { label: "Academic unit", value: "ACADEMIC_UNIT" },
  { label: "Own records only", value: "SELF" },
];
const versionPolicyItems = [
  { label: "Follow published versions", value: "FLOATING" },
  { label: "Pin one published version", value: "PINNED" },
];

// ADR-0023: permissions are grouped by service and by controller group, so a role can take a
// whole group at once. Adding a group copies its current permissions into the draft version.
const ALL_GROUPS = "ALL";
const groupSelection = reactive({ serviceCode: "", groupCode: ALL_GROUPS, scopeSlotKey: "" });
const grantPage = ref(0);
watch(groupSelection, () => {
  grantPage.value = 0;
});
const roleScopeItems = computed(() =>
  roleForm.scopeSlots.map((slot) => ({
    label: `${title(slot.slotKey)} · ${title(slot.scopeType)}`,
    value: slot.slotKey,
  })),
);
watch(
  () => assignmentForm.roleBundleId,
  async (id) => {
    selectedRole.value = roles.value.find((role) => role.id === id);
    if (id && !selectedRole.value) {
      try {
        const detail = await api.request<AccessPage<RoleBundle>>(
          `/api/core/registers/governedRoles?page=0&size=1&summary=true&ids=${encodeURIComponent(id)}`,
        );
        if (id !== assignmentForm.roleBundleId) return;
        selectedRole.value = detail.items[0];
      } catch (error) {
        if (id === assignmentForm.roleBundleId)
          await showError("Role unavailable", api.errorMessage(error));
        return;
      }
    }
    assignmentForm.roleVersionId = selectedRole.value?.currentPublishedVersionId ?? "";
  },
);
watch([selectedRole, assignmentVersionId], async ([role, versionId], _previous, onCleanup) => {
  let stale = false;
  onCleanup(() => {
    stale = true;
  });
  assignmentForm.scopeBindings = {};
  selectedAssignmentVersion.value = undefined;
  if (!role || !versionId) return;
  try {
    const version = await readVersion(role, versionId, true);
    if (stale) return;
    if (!version) throw new Error("The selected role version is no longer published.");
    selectedAssignmentVersion.value = version;
    assignmentForm.scopeBindings = defaultBindings(version.scopeSlots);
  } catch (error) {
    if (!stale) await showError("Published role unavailable", api.errorMessage(error));
  }
});

type AccessPage<Row> = { items: Row[]; totalElements: number; counts?: Record<string, number> };
function accessRegister<Row>(resource: string, items: { value: Row[] }, fields: string[]) {
  const query = reactive({
    page: 1,
    size: 25,
    search: "",
    sort: "",
    direction: "asc",
    filter: "",
    value: "",
  });
  let generation = 0;
  let scope: Record<string, string> = {};
  const state = reactive({ total: 0, counts: {} as Record<string, number>, busy: false });
  async function load() {
    if (resource === "governedAssignments" && !scope.principalReference) return;
    const ticket = ++generation;
    const params = new URLSearchParams({
      page: String(query.page - 1),
      size: String(query.size),
      ...scope,
    });
    if (resource === "governedRoles") {
      params.set("summary", "true");
      const columns = columnParameters(roleQuery);
      if (columns["filter.status"] && "active".startsWith(columns["filter.status"].toLowerCase()))
        columns["filter.status"] = "PUBLISHED";
      for (const [field, value] of Object.entries(columns)) params.set(field, value);
    }
    if (query.search.trim()) params.set("search", query.search.trim());
    if (query.sort) {
      params.set("sort", query.sort);
      params.set("direction", query.direction);
    }
    if (query.filter && query.value.trim())
      params.set("filter." + query.filter, query.value.trim());
    state.busy = true;
    try {
      const result = await api.request<AccessPage<Row>>(
        `/api/core/registers/${resource}?${params}`,
      );
      if (ticket !== generation) return;
      items.value = result.items;
      state.total = result.totalElements;
      state.counts = result.counts ?? {};
      const last = Math.max(1, Math.ceil(result.totalElements / query.size));
      if (query.page > last) {
        query.page = last;
        await load();
      }
    } catch (error) {
      if (ticket !== generation) return;
      items.value = [];
      state.total = 0;
      state.counts = {};
      throw error;
    } finally {
      if (ticket === generation) state.busy = false;
    }
  }
  function reset(nextScope: Record<string, string>) {
    generation++;
    scope = nextScope;
    items.value = [];
    state.total = 0;
    state.busy = false;
    Object.assign(query, { page: 1, search: "", sort: "", filter: "", value: "" });
  }
  async function change(page = 1) {
    query.page = page;
    try {
      await load();
    } catch (error) {
      await showError("Register unavailable", api.errorMessage(error));
    }
  }
  return reactive({
    query,
    fields,
    load,
    change,
    reset,
    get total() {
      return state.total;
    },
    get counts() {
      return state.counts;
    },
    get busy() {
      return state.busy;
    },
  });
}
const roleColumns = [
  { key: "name", label: "Role", searchable: true },
  { key: "permissionCount", label: "Permissions", searchable: false },
  { key: "userCount", label: "Users", searchable: false, hint: "Direct active user assignments" },
  { key: "status", label: "Status", searchable: true },
];
const roleWidths = reactive<Record<string, number | undefined>>({});
const roleQuery = reactive<ColumnQuery>({ filters: [], sort: [] });
const roleRegister = accessRegister("governedRoles", roles, ["code", "name", "status"]);
const expandedRoleId = ref("");
const versions = ref<RoleVersion[]>([]);
const permissions = ref<RoleVersion>();
const versionRegister = accessRegister("governedRoleVersions", versions, [
  "versionNumber",
  "status",
  "changeSummary",
]);
let permissionRequest = 0;
function clearPermissions() {
  permissionRequest++;
  permissions.value = undefined;
}
async function toggleHistory(role: RoleBundle) {
  clearPermissions();
  expandedRoleId.value = expandedRoleId.value === role.id ? "" : role.id;
  versionRegister.reset({ roleId: role.id });
  versionRegister.query.direction = "desc";
  if (!expandedRoleId.value) return;
  if (role.versions?.length) {
    versions.value = role.versions.slice(0, 25);
    return;
  }
  await versionRegister.change();
}
async function togglePermissions(role: RoleBundle, version: RoleVersion) {
  const isOpen = permissions.value?.id === version.id;
  clearPermissions();
  if (isOpen) return;
  const ticket = permissionRequest;
  try {
    const detail = await readVersion(role, version.id);
    if (ticket === permissionRequest) permissions.value = detail;
  } catch (error) {
    if (ticket === permissionRequest)
      await showError("Permissions unavailable", api.errorMessage(error));
  }
}
watch(versions, clearPermissions);
watch(roles, () => {
  expandedRoleId.value = "";
  versionRegister.reset({});
});
const capabilityRegister = accessRegister("authorisationCapabilities", capabilities, [
  "code",
  "name",
  "serviceCode",
  "riskLevel",
]);
const assignmentRegister = accessRegister("governedAssignments", assignments, [
  "roleName",
  "status",
  "startsAt",
]);
const approvalRegister = accessRegister("authorisationApprovals", approvals, [
  "actionCode",
  "targetType",
  "requestedAt",
]);
const syncRegister = accessRegister("keycloakSync", syncEvents, [
  "actionCode",
  "status",
  "createdAt",
]);
const accessPages: Record<string, typeof roleRegister> = {
  roles: roleRegister,
  assignments: assignmentRegister,
  approvals: approvalRegister,
  sync: syncRegister,
  capabilities: capabilityRegister,
};
const currentRegister = computed(() => accessPages[activeDataset.value]);
const route = useRoute();
const linkedApproval = computed(() =>
  route.query.tab === "approvals" && typeof route.query.approvalId === "string"
    ? route.query.approvalId
    : "",
);
if (linkedApproval.value) approvalRegister.reset({ id: linkedApproval.value });
watch(linkedApproval, (id) => {
  if (!canApprove.value) return;
  activeDataset.value = "approvals";
  approvalRegister.reset(id ? { id } : {});
  void approvalRegister.change();
});
function allApprovals() {
  return navigateTo("/operations/authorization?tab=approvals", { replace: true });
}
const initialTab = route.query.tab;
if (
  typeof initialTab === "string" &&
  datasets.value.some((dataset) => dataset.value === initialTab)
)
  activeDataset.value = initialTab;

const assignmentLoadFailed = ref(false);
let previewRevision = 0;
watch(
  assignmentForm,
  () => {
    previewRevision++;
  },
  { flush: "sync" },
);
function clearRequestedRole() {
  Object.assign(assignmentForm, {
    roleBundleId: "",
    roleVersionId: "",
    versionPolicy: "FLOATING",
    startsAt: "",
    endsAt: "",
    scopeBindings: {},
  });
}
watch(principalReference, () => {
  assignmentRegister.reset({});
  assignmentLoadFailed.value = false;
});
watch(
  () => route.query.userId,
  (id) => {
    if (!auth.hasPermission("CORE_USER_MANAGE") || typeof id !== "string" || !id) return;
    void navigateTo(
      {
        path: "/operations/core",
        query: { tab: "users", recordKind: "platform-users", recordId: id, recordAction: "edit" },
      },
      { replace: true },
    );
  },
  { immediate: true },
);
const unitNames = ref<Record<string, string>>({});
watch(assignments, async (rows, _, onCleanup) => {
  let stale = false;
  onCleanup(() => {
    stale = true;
  });
  const ids = rows
    .flatMap((row) => Object.values(row.scopeBindings))
    .filter((value) => value !== "SELF" && value !== "INSTITUTION");
  try {
    const units = await registerRecordsById<{ id: string; name: string }>(
      api,
      "academicUnits",
      ids,
    );
    if (!stale) unitNames.value = Object.fromEntries(units.map((unit) => [unit.id, unit.name]));
  } catch {
    if (!stale) unitNames.value = {};
  }
});
function scopeName(value: string) {
  if (value === "SELF") return "Own records";
  if (value === "INSTITUTION") return "Institution-wide";
  return unitNames.value[value] ?? "Academic unit unavailable";
}
const assignmentIssue = computed(() => {
  if (!selectedAssignmentVersion.value) return "";
  if (!principalReference().startsWith("/")) return "Enter the full group path starting with /.";
  if (missingUnit(selectedAssignmentVersion.value.scopeSlots, assignmentForm.scopeBindings))
    return "Choose an academic unit for each required scope.";
  if (
    assignmentForm.startsAt &&
    assignmentForm.endsAt &&
    assignmentForm.endsAt <= assignmentForm.startsAt
  )
    return "The end must be after the start.";
  if (
    assignments.value.some(
      (item) =>
        item.roleBundleId === assignmentForm.roleBundleId &&
        ["ACTIVE", "PENDING_APPROVAL"].includes(item.status) &&
        sameBindings(item.scopeBindings, resolvedScopeBindings()),
    )
  )
    return "This role is already active or pending for the same scope.";
  return "";
});
watch(activeDataset, (value) => {
  if (value === "capabilities" || value === "sync") void accessPages[value]!.change();
});
watch([() => roleRegister.query.search, roleQuery], (_, __, cleanup) => {
  const timer = setTimeout(() => void roleRegister.change(), 250);
  cleanup(() => clearTimeout(timer));
});
onMounted(loadWorkspace);

async function loadWorkspace() {
  loading.value = true;
  try {
    await Promise.all([
      activeDataset.value === "capabilities" &&
        canViewCapabilities.value &&
        capabilityRegister.load(),
      canViewRoles.value && roleRegister.load(),
      canApprove.value && approvalRegister.load(),
      activeDataset.value === "sync" && canSync.value && syncRegister.load(),
    ]);
    if (!datasets.value.some((dataset) => dataset.value === activeDataset.value)) {
      activeDataset.value = datasets.value[0]?.value ?? "";
    }
  } catch (error) {
    await showError("Authorization governance could not be loaded", api.errorMessage(error));
  } finally {
    loading.value = false;
  }
}

function resetRoleForm() {
  Object.assign(roleForm, {
    code: "",
    name: "",
    description: "",
    changeSummary: "",
    scopeSlots: [
      {
        slotKey: "institution",
        scopeType: "INSTITUTION" as ScopeType,
        required: true,
        description: "Institution-wide access",
      },
    ],
    grants: [],
  });
}

function openRoleCreation() {
  editRequest++;
  editingRoleBundleId.value = null;
  resetRoleForm();
  startEditor();
}

let editRequest = 0;
async function openRoleVersion(role: RoleBundle) {
  const ticket = ++editRequest;
  let source;
  try {
    source = await readVersion(role, role.currentPublishedVersionId);
  } catch (error) {
    if (ticket === editRequest)
      await showError("Role version unavailable", api.errorMessage(error));
    return;
  }
  if (ticket !== editRequest || !source) return;
  editingRoleBundleId.value = role.id;
  Object.assign(roleForm, {
    code: role.code,
    name: role.name,
    description: role.description ?? "",
    changeSummary: "",
    scopeSlots: source.scopeSlots.map((slot) => ({ ...slot, id: undefined })),
    grants: source.grants.map((grant) => ({
      capabilityCode: grant.capabilityCode,
      scopeSlotKey: grant.scopeSlotKey,
      capabilityName: grant.capabilityName,
      serviceCode: grant.serviceCode,
    })),
  });
  startEditor();
}

const permissionSearch = ref("");
const services = ref<string[]>([]);
const selectedService = ref("");
const selectedScope = ref("");
const choices = ref<Capability[]>([]);
const choiceTotal = ref(0);
const choicePage = ref(1);
const loadingChoices = ref(false);
const currentScope = computed(() =>
  roleForm.scopeSlots.find((slot) => slot.slotKey === selectedScope.value)!,
);
const selectedCodes = computed(
  () =>
    new Set(
      roleForm.grants
        .filter((g) => g.scopeSlotKey === selectedScope.value)
        .map((g) => g.capabilityCode),
    ),
);
const selectedByService = computed(() => {
  const counts = new Map<string, number>();
  for (const grant of roleForm.grants) {
    if (grant.scopeSlotKey === selectedScope.value && grant.serviceCode)
      counts.set(grant.serviceCode, (counts.get(grant.serviceCode) ?? 0) + 1);
  }
  return counts;
});
let choiceRequest = 0;
async function startEditor() {
  const ticket = ++choiceRequest;
  permissionSearch.value = "";
  services.value = [];
  choices.value = [];
  selectedScope.value = roleForm.scopeSlots[0]!.slotKey;
  Object.assign(groupSelection, {
    serviceCode: "",
    groupCode: ALL_GROUPS,
    scopeSlotKey: selectedScope.value,
  });
  roleDrawerOpen.value = true;
  loadingChoices.value = true;
  try {
    const result = await api.request<AccessPage<{ id: string }>>(
      "/api/core/lookups/permissionServices?page=0&size=100",
    );
    if (ticket !== choiceRequest) return;
    services.value = result.items.map((item) => item.id);
    const firstSelected = services.value.find((service) => selectedByService.value.has(service));
    await loadChoices(firstSelected || services.value[0] || "");
  } catch (error) {
    if (ticket !== choiceRequest) return;
    loadingChoices.value = false;
    await showError("Permissions unavailable", api.errorMessage(error));
  }
}
async function loadChoices(service: string, page = 1) {
  const ticket = ++choiceRequest;
  selectedService.value = service;
  choicePage.value = page;
  choices.value = [];
  choiceTotal.value = 0;
  loadingChoices.value = true;
  const query = new URLSearchParams({ page: String(page - 1), size: "50", assignable: "true" });
  if (service) query.set("serviceCode", service);
  if (permissionSearch.value.trim()) query.set("search", permissionSearch.value.trim());
  try {
    const result = await api.request<AccessPage<Capability>>(
      "/api/core/registers/authorisationCapabilities?" + query,
    );
    if (ticket !== choiceRequest) return;
    choices.value = result.items.filter((item) => item.assignable);
    choiceTotal.value = result.totalElements;
  } catch (error) {
    if (ticket === choiceRequest)
      await showError("Permissions unavailable", api.errorMessage(error));
  } finally {
    if (ticket === choiceRequest) loadingChoices.value = false;
  }
}
watch(permissionSearch, (term, _, cleanup) => {
  if (!roleDrawerOpen.value || !services.value.length) return;
  const timer = setTimeout(() => void loadChoices(term.trim() ? "" : services.value[0]!), 220);
  cleanup(() => clearTimeout(timer));
});
const displayedServices = computed(() => (permissionSearch.value.trim() ? [""] : services.value));
function togglePermission(capability: Capability) {
  if (selectedCodes.value.has(capability.code)) {
    roleForm.grants = roleForm.grants.filter(
      (grant) =>
        grant.capabilityCode !== capability.code || grant.scopeSlotKey !== selectedScope.value,
    );
  } else if (capability.allowedScopeTypes.includes(currentScope.value.scopeType)) {
    roleForm.grants.push({
      capabilityCode: capability.code,
      capabilityName: capability.name,
      serviceCode: capability.serviceCode,
      scopeSlotKey: selectedScope.value,
    });
  }
}
function selectScope(type: ScopeType) {
  const existing = roleForm.scopeSlots.find((slot) => slot.scopeType === type);
  if (existing) selectedScope.value = existing.slotKey;
  else {
    let key = type === "ACADEMIC_UNIT" ? "academicUnit" : type.toLowerCase();
    while (roleForm.scopeSlots.some((slot) => slot.slotKey === key)) key += "Scope";
    roleForm.scopeSlots.push({ slotKey: key, scopeType: type, required: true });
    selectedScope.value = key;
  }
  groupSelection.scopeSlotKey = selectedScope.value;
}
async function addGroupGrants() {
  const slotKey = groupSelection.scopeSlotKey || roleForm.scopeSlots[0]?.slotKey || "";
  const slot = roleForm.scopeSlots.find((item) => item.slotKey === slotKey);
  if (!groupSelection.serviceCode || !slot) {
    await showError(
      "Choose what to add",
      "Select a service, optionally one of its groups, and the scope the permissions are bound to.",
    );
    return;
  }
  const params = new URLSearchParams({
    page: String(grantPage.value),
    size: "100",
    assignable: "true",
    serviceCode: groupSelection.serviceCode,
  });
  if (groupSelection.groupCode !== ALL_GROUPS) params.set("groupCode", groupSelection.groupCode);
  let selected: Capability[];
  try {
    const result = await api.request<AccessPage<Capability>>(
      `/api/core/registers/authorisationCapabilities?${params}`,
    );
    selected = result.items;
    grantPage.value = (grantPage.value + 1) * 100 < result.totalElements ? grantPage.value + 1 : 0;
  } catch (error) {
    await showError("Permissions unavailable", api.errorMessage(error));
    return;
  }
  const compatible = selected.filter((capability) =>
    capability.allowedScopeTypes.includes(slot.scopeType),
  );
  const held = new Set(
    roleForm.grants.map((grant) => `${grant.capabilityCode}:${grant.scopeSlotKey}`),
  );
  const added = compatible.filter((capability) => !held.has(`${capability.code}:${slotKey}`));
  roleForm.grants = [
    ...roleForm.grants.filter((grant) => grant.capabilityCode),
    ...added.map((capability) => ({
      capabilityCode: capability.code,
      capabilityName: capability.name,
      serviceCode: capability.serviceCode,
      scopeSlotKey: slotKey,
    })),
  ];

  const skipped = selected.length - compatible.length;
  await showSuccess(
    `${added.length} permission${added.length === 1 ? "" : "s"} added`,
    [
      added.length < compatible.length
        ? `${compatible.length - added.length} were already in this role.`
        : "",
      skipped
        ? `${skipped} cannot be bound to a ${title(slot.scopeType).toLowerCase()} scope and were left out.`
        : "",
      grantPage.value
        ? "More permissions are available. Select Add next permissions to continue."
        : "Permissions added to this group later need a new role version.",
    ]
      .filter(Boolean)
      .join(" "),
  );
}

async function saveRole() {
  if (saving.value) return;
  if (
    !/[a-z0-9]/i.test(roleForm.name) ||
    !roleForm.changeSummary.trim() ||
    !roleForm.grants.length ||
    roleForm.grants.some((grant) => !grant.capabilityCode || !grant.scopeSlotKey)
  ) {
    await showError(
      "Complete the role definition",
      "Role name, reason and at least one permission are required.",
    );
    return;
  }
  saving.value = true;
  try {
    const body = {
      ...(editingRoleBundleId.value
        ? {}
        : {
            code: normalizeCode(roleForm.name).slice(0, 100),
            name: roleForm.name.trim(),
            description: roleForm.description.trim(),
          }),
      changeSummary: roleForm.changeSummary.trim(),
      scopeSlots: roleForm.scopeSlots
        .filter((slot) => roleForm.grants.some((grant) => grant.scopeSlotKey === slot.slotKey))
        .map((slot) => ({
          slotKey: slot.slotKey,
          scopeType: slot.scopeType,
          required: slot.required,
          description: slot.description?.trim() || null,
        })),
      grants: roleForm.grants.map((grant) => ({
        capabilityCode: grant.capabilityCode,
        scopeSlotKey: grant.scopeSlotKey,
      })),
    };
    const path = editingRoleBundleId.value
      ? `/api/core/authorization/roles/${editingRoleBundleId.value}/versions`
      : "/api/core/authorization/roles";
    const saved = await api.request<RoleBundle | RoleVersion>(path, { method: "POST", body });
    const versionId = editingRoleBundleId.value
      ? saved.id
      : (saved as RoleBundle).versions?.[0]?.id;
    roleDrawerOpen.value = false;
    try {
      if (!versionId) throw new Error("Missing role version");
      await api.request("/api/core/authorization/role-versions/" + versionId + "/submit", {
        method: "POST",
      });
      await showSuccess("Role submitted for approval");
    } catch {
      await showError(
        "Draft saved, submission failed",
        "Open the role name and submit the saved draft for approval.",
      );
    }
    await loadWorkspace();
  } catch (error) {
    await showError("Role definition could not be saved", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function submitVersion(role: RoleBundle, version: RoleVersion) {
  const confirmed = await confirmAction({
    title: `Submit ${role.name} version ${version.versionNumber}?`,
    text: "Submission locks the definition. Publication requires approval.",
    confirmButtonText: "Submit for approval",
  });
  if (!confirmed) return;
  await perform(
    version.id,
    () =>
      api.request(`/api/core/authorization/role-versions/${version.id}/submit`, {
        method: "POST",
      }),
    "Role version submitted",
  );
}

async function decideApproval(approval: Approval, approved: boolean) {
  if (!canApprove.value || !auth.canCheckRecord(approval.requestedByUserId)) return;
  const selfDecision = auth.isCurrentActor(approval.requestedByUserId);
  const confirmed = await confirmAction({
    title: approved ? "Approve this authorization change?" : "Reject this authorization change?",
    text: selfDecision
      ? "You requested this change. Your decision will be recorded as a Sysadmin override."
      : approved
        ? "Check the permissions, scope, dates and any conflicts before approving."
        : "The maker will need to submit a corrected request.",
    confirmButtonText: approved ? "Approve change" : "Reject change",
    destructive: !approved,
  });
  if (!confirmed) return;
  await perform(
    approval.id,
    async () => {
      await api.request(`/api/core/authorization/approvals/${approval.id}/decision`, {
        method: "POST",
        body: {
          approved,
          comment: selfDecision
            ? "Sysadmin decision on own authorization request."
            : "Reviewed in the authorization governance workspace.",
        },
      });
      if (linkedApproval.value === approval.id) await allApprovals();
    },
    approved ? "Authorization change approved" : "Authorization change rejected",
  );
}

function principalReference() {
  return assignmentForm.groupPath.trim();
}

function resolvedScopeBindings() {
  const bindings: Record<string, string> = {};
  for (const slot of selectedAssignmentVersion.value?.scopeSlots ?? []) {
    const value = assignmentForm.scopeBindings[slot.slotKey];
    if (slot.scopeType === "INSTITUTION") bindings[slot.slotKey] = "INSTITUTION";
    else if (slot.scopeType === "SELF") bindings[slot.slotKey] = "SELF";
    else if (value) bindings[slot.slotKey] = value;
  }
  return bindings;
}

async function requestAssignment() {
  if (!principalReference() || !selectedAssignmentVersion.value) {
    await showError(
      "Choose a principal and role",
      "A Keycloak group and a published role are required.",
    );
    return;
  }
  if (assignmentIssue.value) return showError("Check role assignment", assignmentIssue.value);
  const ticket = previewRevision;
  const confirmed = await confirmAction({
    title: "Request this role assignment?",
    text: "Approval is required before application access or the Keycloak projection changes.",
    confirmButtonText: "Request assignment",
  });
  if (!confirmed || ticket !== previewRevision) return;
  saving.value = true;
  try {
    await api.request("/api/core/authorization/assignments", {
      method: "POST",
      body: {
        principalType: "GROUP",
        principalReference: principalReference(),
        roleBundleId: assignmentForm.roleBundleId,
        roleVersionId:
          assignmentForm.versionPolicy === "PINNED" ? assignmentForm.roleVersionId : null,
        versionPolicy: assignmentForm.versionPolicy,
        scopeBindings: resolvedScopeBindings(),
        startsAt: assignmentForm.startsAt ? new Date(assignmentForm.startsAt).toISOString() : null,
        endsAt: assignmentForm.endsAt ? new Date(assignmentForm.endsAt).toISOString() : null,
      },
    });
    if (ticket === previewRevision) clearRequestedRole();
    await showSuccess(
      "Role assignment requested",
      "A checker must approve the assignment before it becomes effective.",
    );
    await loadWorkspace();
    await loadAssignments();
  } catch (error) {
    await showError("Role assignment could not be requested", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function loadAssignments() {
  if (!principalReference()) {
    await showError("Choose a principal", "Enter a Keycloak group path first.");
    return;
  }
  try {
    assignmentLoadFailed.value = false;
    assignmentRegister.reset({
      principalType: "GROUP",
      principalReference: principalReference(),
    });
    await assignmentRegister.load();
  } catch (error) {
    assignmentLoadFailed.value = true;
    await showError("Assignments could not be loaded", api.errorMessage(error));
  }
}

async function requestRevocation(assignment: Assignment) {
  if (
    assignment.principalType !== "GROUP" ||
    assignment.principalReference !== principalReference()
  )
    return;
  const confirmed = await confirmAction({
    title: `Request revocation of ${assignment.roleName}?`,
    text: "Application access changes when the revocation is approved.",
    confirmButtonText: "Request revocation",
    destructive: true,
  });
  if (!confirmed) return;
  await perform(
    assignment.id,
    () =>
      api.request(`/api/core/authorization/assignments/${assignment.id}/revocation`, {
        method: "POST",
      }),
    "Role revocation requested",
  );
}

async function synchronizeServiceManifests() {
  operatingId.value = "manifest";
  try {
    // ADR-0023: every service publishes its permissions; Core collects them all.
    await api.request("/api/core/authorization/capability-manifests/collect", { method: "POST" });
    await showSuccess("Service capability catalogues synchronized");
    await loadWorkspace();
  } catch (error) {
    await showError("Capability catalogue could not be synchronized", api.errorMessage(error));
  } finally {
    operatingId.value = null;
  }
}

async function resynchronizeKeycloak() {
  const confirmed = await confirmAction({
    title: "Sync roles to Keycloak?",
    text: "Every permission, role, published role's permissions and active assignment is sent to Keycloak again. Access in eMhare does not change.",
    confirmButtonText: "Sync to Keycloak",
  });
  if (!confirmed) return;
  operatingId.value = "keycloak-resync";
  try {
    const summary = await api.request<{
      permissionRoles: number;
      clientRoles: number;
      publishedRoleComposites: number;
      assignmentMappings: number;
    }>("/api/core/authorization/keycloak-sync/resynchronize", { method: "POST" });
    await showSuccess(
      "Keycloak synchronization queued",
      `${summary.clientRoles} roles, ${summary.permissionRoles} permissions and ${summary.assignmentMappings} assignments will be sent to Keycloak.`,
    );
    await loadWorkspace();
  } catch (error) {
    await showError("Keycloak synchronization could not be queued", api.errorMessage(error));
  } finally {
    operatingId.value = null;
  }
}
async function retrySync(event: SyncEvent) {
  await perform(
    event.id,
    () =>
      api.request(`/api/core/authorization/keycloak-sync/${event.id}/retry`, {
        method: "POST",
      }),
    "Keycloak synchronization queued",
  );
}

async function perform(id: string, action: () => Promise<unknown>, successTitle: string) {
  operatingId.value = id;
  try {
    await action();
    await showSuccess(successTitle);
    await loadWorkspace();
  } catch (error) {
    await showError("Authorization operation could not be completed", api.errorMessage(error));
  } finally {
    operatingId.value = null;
  }
}

function roleScopeSummary(version: RoleVersion) {
  return version.scopeSlots
    .map((slot) => `${title(slot.slotKey)} (${title(slot.scopeType)})`)
    .join(" · ");
}

function title(value?: string) {
  if (!value) return "—";
  return value
    .replace(/([a-z])([A-Z])/g, "$1 $2")
    .replaceAll("_", " ")
    .replaceAll("-", " ")
    .toLowerCase()
    .replace(/\b\w/g, (letter) => letter.toUpperCase());
}

function normalizeCode(value: string) {
  return value
    .trim()
    .toUpperCase()
    .replace(/[^A-Z0-9]+/g, "_")
    .replace(/^_+|_+$/g, "");
}

function formatDate(value?: string) {
  return value
    ? new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium", timeStyle: "short" }).format(
        new Date(value),
      )
    : "—";
}

function statusColour(status: string) {
  if (["PUBLISHED", "ACTIVE", "SYNCED", "APPROVED"].includes(status)) return "success";
  if (["DRAFT", "PENDING", "PENDING_APPROVAL", "PROCESSING"].includes(status)) return "warning";
  if (["FAILED", "DRIFTED", "REJECTED", "REVOKED"].includes(status)) return "error";
  return "neutral";
}
</script>

<template>
  <UDashboardPanel>
    <template #header>
      <UDashboardNavbar title="Roles &amp; Permissions">
        <template #right>
          <UButton
            v-if="primaryTabs.length && settingsTabs.length"
            :label="inSettings ? 'Back to roles' : 'Access settings'"
            color="neutral"
            variant="ghost"
            :icon="inSettings ? 'i-lucide-arrow-left' : 'i-lucide-settings'"
            @click="switchWorkspace"
          />
          <UButton
            v-if="canManageRoles && activeDataset === 'roles'"
            label="New role"
            icon="i-lucide-plus"
            color="primary"
            @click="openRoleCreation"
          />
        </template>
      </UDashboardNavbar>
    </template>

    <template #body>
      <div class="min-w-0 space-y-3">
        <UTabs
          v-model="activeDataset"
          :items="inSettings ? settingsTabs : primaryTabs"
          :content="false"
          variant="link"
          class="w-fit max-w-full"
        />
        <form
          v-if="
            currentRegister &&
            activeDataset !== 'roles' &&
            (activeDataset !== 'assignments' ||
              assignmentRegister.total > 25 ||
              assignmentRegister.query.search ||
              assignmentRegister.query.filter)
          "
          class="flex flex-wrap items-center gap-2"
          @submit.prevent="currentRegister.change()"
        >
          <UInput
            v-model="currentRegister.query.search"
            aria-label="Search register"
            placeholder="Search register"
            icon="i-lucide-search"
          />
          <select
            v-model="currentRegister.query.filter"
            aria-label="Filter column"
            class="rounded border border-muted bg-default p-1.5 text-sm"
          >
            <option value="">Filter by</option>
            <option v-for="field in currentRegister.fields" :key="field" :value="field">
              {{ title(field.replace(/([A-Z])/g, " $1")) }}
            </option>
          </select>
          <UInput
            v-if="currentRegister.query.filter"
            v-model="currentRegister.query.value"
            aria-label="Filter value"
            placeholder="Filter value"
          />
          <select
            v-model="currentRegister.query.sort"
            aria-label="Sort by"
            class="rounded border border-muted bg-default p-1.5 text-sm"
          >
            <option value="">Default order</option>
            <option v-for="field in currentRegister.fields" :key="field" :value="field">
              {{ title(field.replace(/([A-Z])/g, " $1")) }}
            </option>
          </select>
          <select
            v-if="currentRegister.query.sort"
            v-model="currentRegister.query.direction"
            aria-label="Direction"
            class="rounded border border-muted bg-default p-1.5 text-sm"
          >
            <option value="asc">Ascending</option>
            <option value="desc">Descending</option>
          </select>
          <UButton label="Apply" type="submit" :loading="currentRegister.busy" />
          <span class="ml-auto text-xs text-muted">{{ currentRegister.total }} records</span>
          <select
            v-if="currentRegister.total > 10"
            v-model.number="currentRegister.query.size"
            @change="currentRegister.change()"
            aria-label="Records per page"
            class="rounded border border-muted bg-default p-1.5 text-sm"
          >
            <option v-for="size in [10, 25, 50, 100]" :key="size" :value="size">
              {{ size }} per page
            </option>
          </select>
          <UPagination
            v-if="currentRegister.total > currentRegister.query.size"
            :total="currentRegister.total"
            :page="currentRegister.query.page"
            :items-per-page="currentRegister.query.size"
            @update:page="currentRegister.change($event)"
          />
        </form>
        <UCard v-if="activeDataset === 'roles'" :ui="{ body: 'p-0' }">
          <EmhareTableReport
            resource="governedRoles"
            :criteria="{
              summary: true,
              search: roleRegister.query.search,
              ...columnParameters(roleQuery),
            }"
            :total="roleRegister.total"
          />
          <div class="flex flex-wrap items-center justify-between gap-3 p-4">
            <UInput
              v-model="roleRegister.query.search"
              type="search"
              aria-label="Search roles"
              placeholder="Search roles"
              icon="i-lucide-search"
              class="w-full sm:w-80"
              :loading="roleRegister.busy"
            />
          </div>
          <div class="overflow-x-auto">
            <table class="w-full text-left text-sm" aria-label="Roles">
              <thead class="border-y border-muted bg-elevated/50 text-muted">
                <tr>
                  <th
                    v-for="column in roleColumns"
                    :key="column.key"
                    :title="column.hint"
                    :style="columnSize(roleWidths[column.key])"
                    class="px-4 py-3 font-medium"
                  >
                    <EmhareColumnHeader
                      :label="column.label"
                      :sortable="column.searchable"
                      :filterable="column.searchable"
                      :direction="
                        roleQuery.sort?.find((item) => item.key === column.key)?.direction
                      "
                      :filter="
                        String(
                          roleQuery.filters?.find((item) => item.key === column.key)?.value ?? '',
                        )
                      "
                      :width="roleWidths[column.key]"
                      @sort="roleQuery.sort = nextColumnSort(roleQuery, column.key)"
                      @filter="roleQuery.filters = nextColumnFilters(roleQuery, column.key, $event)"
                      @resize="roleWidths[column.key] = $event"
                    />
                  </th>
                  <th><span class="sr-only">Actions</span></th>
                </tr>
              </thead>
              <tbody class="divide-y divide-muted">
                <template v-for="role in roles" :key="role.id">
                  <tr class="hover:bg-elevated/30">
                    <td class="px-4 py-3">
                      <button
                        type="button"
                        class="cursor-pointer text-left font-semibold text-primary hover:underline"
                        :aria-expanded="expandedRoleId === role.id"
                        title="View role history"
                        @click="toggleHistory(role)"
                      >
                        {{ role.name }}
                      </button>
                    </td>
                    <td class="px-3">{{ role.permissionCount ?? "—" }}</td>
                    <td class="px-3">{{ role.userCount ?? "—" }}</td>
                    <td class="px-3">
                      <UBadge
                        :label="role.status === 'PUBLISHED' ? 'Active' : title(role.status)"
                        :color="statusColour(role.status)"
                        variant="subtle"
                      />
                    </td>
                    <td class="px-4 py-2 text-right">
                      <UButton
                        v-if="canManageRoles && role.status !== 'RETIRED'"
                        label="Edit"
                        icon="i-lucide-pencil"
                        variant="ghost"
                        size="sm"
                        @click="openRoleVersion(role)"
                      />
                    </td>
                  </tr>
                  <tr v-if="expandedRoleId === role.id">
                    <td colspan="5" class="px-4 pb-4">
                      <p v-if="role.description" class="mt-3 text-sm text-muted">
                        {{ role.description }}
                      </p>
                      <section
                        v-if="expandedRoleId === role.id"
                        :aria-label="role.name + ' versions'"
                        class="mt-4"
                      >
                        <p v-if="role.versions?.length" class="text-sm text-muted">
                          Showing recent versions during a server update. Refresh to search the full
                          history.
                        </p>
                        <form
                          v-else
                          class="flex flex-wrap items-center gap-2"
                          @submit.prevent="versionRegister.change()"
                        >
                          <UInput
                            v-model="versionRegister.query.search"
                            aria-label="Search role versions"
                            placeholder="Search role versions"
                            icon="i-lucide-search"
                          />
                          <select
                            aria-label="Version status"
                            v-model="versionRegister.query.value"
                            class="rounded border border-muted bg-default p-1.5 text-sm"
                            @change="
                              versionRegister.query.filter = 'status';
                              versionRegister.change();
                            "
                          >
                            <option value="">All statuses</option>
                            <option
                              v-for="status in [
                                'DRAFT',
                                'PENDING_APPROVAL',
                                'APPROVED',
                                'PUBLISHED',
                                'REJECTED',
                                'SUPERSEDED',
                              ]"
                              :key="status"
                              :value="status"
                            >
                              {{ title(status) }}
                            </option>
                          </select>
                          <select
                            aria-label="Version order"
                            v-model="versionRegister.query.direction"
                            class="rounded border border-muted bg-default p-1.5 text-sm"
                            @change="
                              versionRegister.query.sort = 'versionNumber';
                              versionRegister.change();
                            "
                          >
                            <option value="desc">Newest first</option>
                            <option value="asc">Oldest first</option>
                          </select>
                          <UButton
                            label="Search versions"
                            type="submit"
                            :loading="versionRegister.busy"
                          />
                          <UPagination
                            v-if="versionRegister.total > versionRegister.query.size"
                            :total="versionRegister.total"
                            :page="versionRegister.query.page"
                            :items-per-page="versionRegister.query.size"
                            @update:page="versionRegister.change($event)"
                          />
                        </form>
                        <p
                          v-if="!versionRegister.busy && !versions.length"
                          class="mt-3 text-sm text-muted"
                        >
                          No versions match.
                        </p>
                        <div class="mt-3 grid gap-3 lg:grid-cols-2">
                          <div
                            v-for="version in versions"
                            :key="version.id"
                            class="rounded-lg border border-muted p-3"
                          >
                            <div class="flex items-center justify-between gap-3">
                              <p class="font-medium">
                                <EmhareCompactRecordLink
                                  kind="authorization-role-versions"
                                  :record-id="version.id"
                                >
                                  Version {{ version.versionNumber }}
                                </EmhareCompactRecordLink>
                              </p>
                              <UBadge
                                :label="title(version.status)"
                                :color="statusColour(version.status)"
                                variant="subtle"
                              />
                            </div>
                            <p class="mt-1 text-xs text-muted">{{ version.changeSummary }}</p>
                            <template v-if="permissions && permissions.id === version.id">
                              <p class="mt-2 text-xs text-muted">
                                {{ permissions.grants.length }} permissions ·
                                {{ roleScopeSummary(permissions) }}
                              </p>
                              <div class="mt-3 flex flex-wrap gap-1">
                                <UBadge
                                  v-for="grant in permissions.grants"
                                  :key="`${grant.capabilityCode}:${grant.scopeSlotKey}`"
                                  :label="`${grant.capabilityName || title(grant.capabilityCode)} · ${title(grant.scopeSlotKey)}`"
                                  color="neutral"
                                  variant="outline"
                                />
                              </div>
                            </template>
                            <div class="mt-3 flex items-center justify-between">
                              <UButton
                                :label="
                                  permissions?.id === version.id
                                    ? 'Hide permissions'
                                    : 'View permissions'
                                "
                                color="neutral"
                                variant="outline"
                                size="xs"
                                @click="togglePermissions(role, version)"
                              />
                              <UButton
                                v-if="canManageRoles && version.status === 'DRAFT'"
                                label="Submit for approval"
                                size="xs"
                                :loading="operatingId === version.id"
                                @click="submitVersion(role, version)"
                              />
                            </div>
                          </div>
                        </div>
                      </section>
                    </td></tr
                ></template>
              </tbody>
            </table>
            <p v-if="!roles.length" class="p-6 text-center text-sm text-muted">
              {{ loading ? "Loading roles…" : "No matching roles." }}
            </p>
          </div>
          <UPagination
            v-if="roleRegister.total > roleRegister.query.size"
            class="border-t border-muted p-3"
            :total="roleRegister.total"
            :page="roleRegister.query.page"
            :items-per-page="roleRegister.query.size"
            @update:page="roleRegister.change($event)"
          />
        </UCard>
        <div
          v-if="activeDataset === 'assignments'"
          class="grid gap-5 xl:grid-cols-[minmax(0,1.1fr)_minmax(360px,0.9fr)]"
        >
          <UCard>
            <template #header
              ><div>
                <h2 class="text-lg font-semibold">Assign a group role</h2>
                <p class="mt-1 text-sm text-muted">
                  Assign published roles to Keycloak groups. Manage individual roles on the user
                  profile.
                </p>
              </div></template
            >
            <div class="grid gap-4 sm:grid-cols-2">
              <UFormField
                class="sm:col-span-2"
                label="Keycloak group path"
                required
                description="Use the full realm group path, for example /faculties/engineering/admissions."
                ><UInput
                  v-model="assignmentForm.groupPath"
                  class="w-full"
                  placeholder="/faculties/engineering/admissions"
              /></UFormField>
              <UFormField label="Role" class="sm:col-span-2" required
                ><EmhareRemoteSelect
                  aria-label="Role"
                  class="w-full"
                  v-model="assignmentForm.roleBundleId"
                  resource="governedRoles"
                  placeholder="Search published roles"
                  :format-label="publishedRoleLabel"
              /></UFormField>
            </div>
            <details class="mt-4 text-sm">
              <summary class="cursor-pointer text-primary font-medium">Version and dates</summary>
              <div class="mt-3 grid gap-4 sm:grid-cols-2">
                <UFormField label="Version policy" required
                  ><USelect
                    v-model="assignmentForm.versionPolicy"
                    :items="versionPolicyItems"
                    class="w-full"
                /></UFormField>
                <UFormField
                  v-if="assignmentForm.versionPolicy === 'PINNED'"
                  label="Published version"
                  required
                  ><EmhareRemoteSelect
                    v-if="assignmentForm.roleBundleId"
                    :key="assignmentForm.roleBundleId"
                    role="combobox"
                    aria-label="Published version"
                    v-model="assignmentForm.roleVersionId"
                    resource="/api/core/lookups/governedRoleVersions"
                    :params="{ roleId: assignmentForm.roleBundleId }"
                    class="w-full"
                /></UFormField>
                <UFormField label="Starts at"
                  ><UInput v-model="assignmentForm.startsAt" type="datetime-local" class="w-full"
                /></UFormField>
                <UFormField label="Ends at"
                  ><UInput v-model="assignmentForm.endsAt" type="datetime-local" class="w-full"
                /></UFormField>
              </div>
            </details>
            <div v-if="selectedAssignmentVersion" class="mt-5 rounded-lg border border-muted p-4">
              <p class="text-sm font-semibold">Where this role applies</p>
              <div class="mt-3 grid gap-4 sm:grid-cols-2">
                <template v-for="slot in selectedAssignmentVersion.scopeSlots" :key="slot.slotKey">
                  <UFormField
                    v-if="slot.scopeType === 'ACADEMIC_UNIT'"
                    :label="title(slot.slotKey)"
                    :required="slot.required"
                    ><EmhareRemoteSelect
                      v-model="assignmentForm.scopeBindings[slot.slotKey]"
                      resource="academicUnits"
                      placeholder="Choose an academic unit"
                      :params="{ status: 'ACTIVE' }"
                      class="w-full"
                  /></UFormField>
                  <UFormField v-else :label="title(slot.slotKey)"
                    ><UInput
                      :model-value="
                        slot.scopeType === 'INSTITUTION' ? 'Institution' : 'Assigned principal'
                      "
                      class="w-full"
                      disabled
                  /></UFormField>
                </template>
              </div>
            </div>
            <p v-if="assignmentIssue" role="alert" class="mt-3 text-sm text-error">
              {{ assignmentIssue }}
            </p>
            <div class="mt-5 flex flex-wrap justify-end gap-2">
              <UButton
                label="Review assignments"
                color="neutral"
                variant="outline"
                @click="loadAssignments"
              /><UButton
                label="Request assignment"
                color="primary"
                icon="i-lucide-send"
                :loading="saving"
                @click="requestAssignment"
              />
            </div>
          </UCard>

          <UCard class="min-w-0">
            <template #header
              ><div>
                <p class="text-xs uppercase text-primary">Selected group</p>
                <h2 class="mt-1 text-lg font-semibold">Role assignments</h2>
                <p class="mt-1 text-sm text-muted">
                  Review the roles assigned to this group and their scope.
                </p>
              </div></template
            >
            <div class="divide-y divide-muted">
              <div
                v-for="assignment in assignments"
                :key="assignment.id"
                class="flex flex-wrap items-start justify-between gap-4 py-3 first:pt-0 last:pb-0"
              >
                <div class="min-w-0 break-words">
                  <div class="flex flex-wrap items-center gap-2">
                    <p class="font-medium">
                      <EmhareCompactRecordLink
                        kind="authorization-assignments"
                        :record-id="assignment.id"
                      >
                        {{ assignment.roleName }}
                      </EmhareCompactRecordLink>
                    </p>
                    <UBadge
                      :label="title(assignment.status)"
                      :color="statusColour(assignment.status)"
                      variant="subtle"
                    />
                  </div>
                  <p class="mt-1 font-mono text-xs text-primary">
                    {{ assignment.roleCode }} · {{ title(assignment.versionPolicy) }}
                  </p>
                  <p class="mt-1 text-xs text-muted">
                    {{
                      Object.entries(assignment.scopeBindings)
                        .map(([key, value]) =>
                          value === "INSTITUTION" || value === "SELF"
                            ? scopeName(value)
                            : `${title(key)} · ${scopeName(value)}`,
                        )
                        .join(" · ")
                    }}
                    · starts {{ formatDate(assignment.startsAt)
                    }}<span v-if="assignment.endsAt">
                      · ends {{ formatDate(assignment.endsAt) }}</span
                    >
                  </p>
                </div>
                <UButton
                  v-if="assignment.status === 'ACTIVE' && assignment.principalType === 'GROUP'"
                  label="Request revocation"
                  size="xs"
                  color="error"
                  variant="outline"
                  :loading="operatingId === assignment.id"
                  @click="requestRevocation(assignment)"
                />
              </div>
              <p v-if="!assignments.length" class="p-6 text-center text-sm text-muted">
                {{
                  assignmentRegister.busy
                    ? "Loading roles…"
                    : assignmentLoadFailed
                      ? "Unable to load roles. Try again."
                      : !principalReference()
                        ? "Enter a group path to see its roles."
                        : !assignmentRegister.total
                          ? "Use Review assignments to check this group."
                          : "No matching role assignments."
                }}
              </p>
            </div>
          </UCard>
        </div>
        <UCard v-if="activeDataset === 'approvals'" :ui="{ body: 'p-0' }">
          <div class="flex items-center justify-between border-b border-muted p-4">
            <h2 class="font-semibold">Approval queue</h2>
            <UButton
              v-if="linkedApproval"
              variant="outline"
              size="sm"
              label="All approvals"
              @click="allApprovals"
            />
          </div>
          <div class="divide-y divide-muted">
            <article
              v-for="approval in approvals"
              :key="approval.id"
              class="flex flex-wrap items-start justify-between gap-4 p-4"
            >
              <div>
                <div class="flex items-center gap-2">
                  <p class="font-medium">
                    <EmhareCompactRecordLink
                      kind="authorization-approvals"
                      :record-id="approval.id"
                    >
                      {{ title(approval.actionCode) }}
                    </EmhareCompactRecordLink>
                  </p>
                  <UBadge :label="title(approval.targetType)" color="neutral" variant="outline" />
                </div>
                <p class="mt-1 font-medium">
                  {{
                    approval.requestSnapshot.roleName ||
                    title(String(approval.requestSnapshot.roleCode || ""))
                  }}
                </p>
                <p v-if="approval.requestSnapshot.reason" class="text-sm">
                  {{ approval.requestSnapshot.reason }}
                </p>
                <details class="mt-2 text-sm text-muted">
                  <summary class="cursor-pointer text-primary">Review changes</summary>
                  <dl class="mt-2 space-y-1">
                    <div
                      v-for="(value, key) in approval.requestSnapshot"
                      :key="key"
                      class="flex flex-wrap gap-2"
                    >
                      <dt class="font-medium">
                        {{ key === "capabilities" ? "Permissions" : title(String(key)) }}
                      </dt>
                      <dd class="break-words">
                        {{
                          Array.isArray(value)
                            ? value.map((item) => title(String(item))).join(", ")
                            : value && typeof value === "object"
                              ? Object.entries(value)
                                  .map(([label, item]) => title(label) + " · " + item)
                                  .join(", ")
                              : value
                        }}
                      </dd>
                    </div>
                  </dl>
                </details>
                <p class="mt-1 text-xs text-muted">
                  Requested {{ formatDate(approval.requestedAt) }}
                </p>
              </div>
              <div class="flex gap-2">
                <UButton
                  label="Approve"
                  size="sm"
                  :loading="operatingId === approval.id"
                  :disabled="!canApprove || !auth.canCheckRecord(approval.requestedByUserId)"
                  @click="decideApproval(approval, true)"
                /><UButton
                  label="Reject"
                  size="sm"
                  color="error"
                  variant="outline"
                  :disabled="!canApprove || !auth.canCheckRecord(approval.requestedByUserId)"
                  @click="decideApproval(approval, false)"
                />
              </div>
            </article>
            <p v-if="!approvals.length" class="p-8 text-center text-sm text-muted">
              {{
                linkedApproval
                  ? "This request is no longer pending."
                  : "No authorization changes are awaiting a decision."
              }}
            </p>
          </div>
        </UCard>

        <UCard v-if="activeDataset === 'sync'" :ui="{ body: 'p-0' }">
          <div class="flex flex-wrap items-center justify-between gap-3 border-b border-muted p-4">
            <div>
              <p class="text-xs uppercase text-primary">Downstream projection</p>
              <h2 class="mt-1 text-lg font-semibold">Keycloak synchronization and drift</h2>
              <p class="mt-1 text-sm text-muted">
                Application access remains authoritative. Durable events retry role and user/group
                client-role projections without widening access when Keycloak is unavailable.
              </p>
            </div>
            <UButton
              label="Sync to Keycloak"
              icon="i-lucide-refresh-cw"
              color="primary"
              :loading="operatingId === 'keycloak-resync'"
              @click="resynchronizeKeycloak"
            />
          </div>
          <div class="divide-y divide-muted">
            <div
              v-for="event in syncEvents"
              :key="event.id"
              class="flex flex-wrap items-start justify-between gap-4 p-4"
            >
              <div>
                <div class="flex items-center gap-2">
                  <p class="font-medium">
                    <EmhareCompactRecordLink kind="authorization-sync-events" :record-id="event.id">
                      {{ title(event.actionCode) }}
                    </EmhareCompactRecordLink>
                  </p>
                  <UBadge
                    :label="title(event.status)"
                    :color="statusColour(event.status)"
                    variant="subtle"
                  />
                </div>
                <p class="mt-1 text-xs text-muted">
                  {{ title(event.aggregateType) }} · attempt {{ event.attemptCount
                  }}<span v-if="event.nextAttemptAt">
                    · next {{ formatDate(event.nextAttemptAt) }}</span
                  >
                </p>
                <p v-if="event.lastError" class="mt-2 text-sm text-error">
                  {{ event.lastError }}
                </p>
              </div>
              <UButton
                v-if="['FAILED', 'DRIFTED'].includes(event.status)"
                label="Retry"
                icon="i-lucide-refresh-cw"
                size="sm"
                color="neutral"
                variant="outline"
                :loading="operatingId === event.id"
                @click="retrySync(event)"
              />
            </div>
            <p v-if="!syncEvents.length" class="p-8 text-center text-sm text-muted">
              No Keycloak projection events are pending.
            </p>
          </div>
        </UCard>

        <UCard v-if="activeDataset === 'capabilities'" :ui="{ body: 'p-0' }">
          <div class="flex flex-wrap items-center justify-between gap-3 border-b border-muted p-4">
            <div>
              <p class="text-xs uppercase text-primary">Code-owned contracts</p>
              <h2 class="mt-1 text-lg font-semibold">Semantic capability catalogue</h2>
              <p class="mt-1 text-sm text-muted">
                Services publish stable business actions and valid scope types. Administrators
                compose them; they do not invent capabilities.
              </p>
            </div>
            <UButton
              v-if="canSync"
              label="Sync service manifests"
              icon="i-lucide-refresh-cw"
              color="neutral"
              variant="outline"
              :loading="operatingId === 'manifest'"
              @click="synchronizeServiceManifests"
            />
          </div>
          <div class="divide-y divide-muted">
            <article v-for="capability in capabilities" :key="capability.id" class="p-4">
              <div class="flex flex-wrap items-center gap-2">
                <p class="font-mono text-xs text-primary">
                  <EmhareCompactRecordLink
                    kind="authorization-capabilities"
                    :record-id="capability.id"
                  >
                    {{ capability.code }}
                  </EmhareCompactRecordLink>
                </p>
                <UBadge :label="capability.serviceCode" color="neutral" variant="outline" /><UBadge
                  :label="title(capability.riskLevel)"
                  :color="
                    capability.riskLevel === 'CRITICAL'
                      ? 'error'
                      : capability.riskLevel === 'ELEVATED'
                        ? 'warning'
                        : 'neutral'
                  "
                  variant="subtle"
                /><UBadge
                  v-if="!capability.assignable"
                  label="Retired"
                  color="error"
                  variant="outline"
                />
              </div>
              <h3 class="mt-1 font-medium">{{ capability.name }}</h3>
              <p class="mt-1 text-sm text-muted">{{ capability.description }}</p>
              <div v-if="capability.groups?.length" class="mt-2 flex flex-wrap gap-1">
                <UBadge
                  v-for="group in capability.groups"
                  :key="group.code"
                  :label="group.name"
                  color="primary"
                  variant="subtle"
                  size="sm"
                />
              </div>
              <p class="mt-2 text-xs text-muted">
                Scopes: {{ capability.allowedScopeTypes.map(title).join(", ") }} · manifest
                {{ capability.manifestVersion }}
              </p>
            </article>
            <p v-if="!capabilities.length" class="p-8 text-center text-sm text-muted">
              Synchronize a service capability manifest before composing roles.
            </p>
          </div>
        </UCard>
      </div>
    </template>
  </UDashboardPanel>

  <EmhareRecordDrawer
    v-model:open="roleDrawerOpen"
    presentation="page"
    :title="editingRoleBundleId ? 'Edit role' : 'New role'"
  >
    <template #body>
      <form
        id="authorization-role-form"
        class="mx-auto max-w-4xl space-y-5"
        @submit.prevent="saveRole"
      >
        <div class="grid gap-4 sm:grid-cols-2">
          <UFormField label="Role name" required
            ><UInput
              v-model="roleForm.name"
              :disabled="!!editingRoleBundleId"
              class="w-full"
              maxlength="180"
              required
          /></UFormField>
          <UFormField label="Access scope" required>
            <USelect
              v-if="currentScope"
              class="w-full"
              :items="scopeTypeItems"
              :model-value="currentScope.scopeType"
              @update:model-value="selectScope($event as ScopeType)"
            />
          </UFormField>
        </div>
        <div v-if="roleForm.scopeSlots.length > 1" class="flex flex-wrap gap-2">
          <p class="w-full text-sm text-muted">
            Each scope keeps its own permissions. Select a scope to review or change them.
          </p>
          <UButton
            v-for="slot in roleForm.scopeSlots"
            :key="slot.slotKey"
            :variant="slot.slotKey === selectedScope ? 'soft' : 'ghost'"
            size="sm"
            :label="
              title(slot.slotKey) +
              ' (' +
              roleForm.grants.filter((g) => g.scopeSlotKey === slot.slotKey).length +
              ')'
            "
            @click="selectedScope = groupSelection.scopeSlotKey = slot.slotKey"
          />
        </div>
        <section class="overflow-hidden rounded-lg border border-muted">
          <div class="flex flex-wrap items-center justify-between gap-2 p-4">
            <h3 class="font-semibold">Permissions</h3>
            <UInput
              v-model="permissionSearch"
              placeholder="Search permissions"
              aria-label="Search permissions"
              icon="i-lucide-search"
              type="search"
              :disabled="!services.length"
            />
          </div>
          <div v-for="service in displayedServices" :key="service" class="border-t border-muted">
            <button
              type="button"
              class="flex w-full cursor-pointer items-center gap-2 px-4 py-3 text-sm font-semibold hover:bg-elevated/50"
              :aria-expanded="selectedService === service"
              @click="
                selectedService === service ? (selectedService = 'closed') : loadChoices(service)
              "
            >
              <UIcon
                :name="
                  selectedService === service ? 'i-lucide-chevron-down' : 'i-lucide-chevron-right'
                "
              />
              {{ service ? title(service) : "Search results" }}
              <span v-if="service" class="ml-auto text-xs font-normal text-muted"
                >{{ selectedByService.get(service) ?? 0 }} selected</span
              >
            </button>
            <template v-if="selectedService === service">
              <p v-if="loadingChoices" class="px-5 pb-4 text-sm text-muted">Loading permissions…</p>
              <p v-else-if="!choices.length" class="px-5 pb-4 text-sm text-muted">
                No matching permissions.
              </p>
              <div v-else class="grid gap-3 px-6 pb-4 sm:grid-cols-2">
                <UCheckbox
                  v-for="choice in choices"
                  :key="choice.code"
                  :label="choice.name"
                  :title="choice.description"
                  :model-value="selectedCodes.has(choice.code)"
                  :disabled="
                    !choice.allowedScopeTypes.includes(currentScope.scopeType) &&
                    !selectedCodes.has(choice.code)
                  "
                  :description="
                    choice.allowedScopeTypes.includes(currentScope.scopeType)
                      ? undefined
                      : 'Requires ' + choice.allowedScopeTypes.map(title).join(' or ')
                  "
                  @update:model-value="togglePermission(choice)"
                />
              </div>
              <UPagination
                v-if="choiceTotal > 50"
                :page="choicePage"
                :total="choiceTotal"
                :items-per-page="50"
                @update:page="loadChoices(service, $event)"
              />
            </template>
          </div>
          <p v-if="!services.length" class="px-4 pb-4 text-muted">
            {{ loadingChoices ? "Loading permissions…" : "Permissions unavailable" }}
          </p>
        </section>
        <details class="text-sm">
          <summary class="cursor-pointer text-primary">
            Selected permissions ({{ roleForm.grants.length }})
          </summary>
          <div
            v-for="(grant, index) in roleForm.grants"
            :key="grant.capabilityCode + grant.scopeSlotKey"
            class="flex items-center justify-between border-b border-muted py-1"
          >
            {{ grant.capabilityName || title(grant.capabilityCode) }} ·
            {{ title(grant.scopeSlotKey) }}
            <UButton
              variant="ghost"
              color="error"
              size="xs"
              label="Remove"
              @click="roleForm.grants.splice(index, 1)"
            />
          </div>
        </details>
        <details class="text-sm">
          <summary class="cursor-pointer text-primary">Add permissions in bulk</summary>
          <div
            class="mt-3 grid gap-3 rounded-lg border border-primary/30 bg-primary/5 p-3 sm:grid-cols-[minmax(0,1fr)_minmax(0,1fr)_minmax(0,1fr)_auto]"
          >
            <UFormField label="Service"
              ><EmhareRemoteSelect
                aria-label="Service"
                class="w-full"
                v-model="groupSelection.serviceCode"
                resource="/api/core/lookups/permissionServices"
                @update:model-value="groupSelection.groupCode = ALL_GROUPS"
            /></UFormField>
            <UFormField label="Permission group"
              ><EmhareRemoteSelect
                aria-label="Permission group"
                class="w-full"
                v-model="groupSelection.groupCode"
                resource="/api/core/lookups/permissionGroups"
                :params="{ serviceCode: groupSelection.serviceCode }"
                :disabled="!groupSelection.serviceCode"
                :items="[{ label: 'Every group', value: ALL_GROUPS }]"
            /></UFormField>
            <UFormField label="Scope for added permissions"
              ><USelectMenu
                role="combobox"
                value-key="value"
                aria-label="Scope for added permissions"
                v-model="groupSelection.scopeSlotKey"
                :items="roleScopeItems"
                class="w-full"
            /></UFormField>
            <div class="flex items-end">
              <UButton
                type="button"
                :label="grantPage ? 'Add next permissions' : 'Add group permissions'"
                icon="i-lucide-list-plus"
                color="primary"
                variant="soft"
                @click="addGroupGrants"
              />
            </div>
          </div>
        </details>
        <UFormField label="Reason for change" required
          ><UTextarea
            v-model="roleForm.changeSummary"
            class="w-full"
            placeholder="Why is this change needed?"
            :rows="2"
            required
        /></UFormField>
      </form>
    </template>
    <template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="roleDrawerOpen = false"
        /><UButton
          type="submit"
          form="authorization-role-form"
          label="Submit for approval"
          icon="i-lucide-save"
          :loading="saving"
        /></div
    ></template>
  </EmhareRecordDrawer>
</template>
