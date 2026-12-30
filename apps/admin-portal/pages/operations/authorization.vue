<script setup lang="ts">
import {
  defaultBindings,
  missingUnit,
  publishedRoleLabel,
  sameBindings,
} from "@emhare/portal-shell/utils/role-assignment";
import { registerRecordsById } from "@emhare/portal-shell/utils/register-page";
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
type EffectiveGrant = {
  assignmentId?: string;
  roleCode: string;
  capabilityCode: string;
  scopeType: ScopeType;
  scopeId?: string;
};
type EffectiveAccess = {
  userId: string;
  grants: EffectiveGrant[];
  conflicts: {
    severity: string;
    capabilityACode: string;
    capabilityBCode: string;
    message: string;
  }[];
  permissionEpoch: number;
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
const effectiveAccess = ref<EffectiveAccess | null>(null);

const roleForm = reactive({
  code: "",
  name: "",
  description: "",
  changeSummary: "",
  scopeSlots: [] as ScopeSlot[],
  grants: [] as CapabilityGrant[],
});
const assignmentForm = reactive({
  principalType: "USER" as PrincipalType,
  userId: "",
  groupPath: "",
  roleBundleId: "",
  versionPolicy: "FLOATING" as VersionPolicy,
  roleVersionId: "",
  startsAt: "",
  endsAt: "",
  scopeBindings: {} as Record<string, string>,
});
const accessUserId = ref("");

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
    canViewRoles.value
      ? { label: "Roles", value: "roles", icon: "i-lucide-layers-3", badge: roleRegister.total }
      : null,
    canAssign.value
      ? {
          label: "Assignments",
          value: "assignments",
          icon: "i-lucide-user-round-cog",
          badge: assignmentRegister.total,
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
    canViewRoles.value
      ? {
          label: "Effective access",
          value: "effective",
          icon: "i-lucide-shield-check",
        }
      : null,
    canSync.value
      ? {
          label: "Keycloak sync",
          value: "sync",
          icon: "i-lucide-refresh-cw",
          badge: syncRegister.counts.pending ?? 0,
        }
      : null,
    canViewCapabilities.value
      ? {
          label: "Capability catalogue",
          value: "capabilities",
          icon: "i-lucide-package-search",
          badge: capabilityRegister.counts.assignable ?? 0,
        }
      : null,
  ].filter((dataset) => dataset !== null),
);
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
  { label: "Institution", value: "INSTITUTION" },
  { label: "Academic unit", value: "ACADEMIC_UNIT" },
  { label: "Self", value: "SELF" },
];
const principalTypeItems = [
  { label: "User", value: "USER" },
  { label: "Keycloak group", value: "GROUP" },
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
const pendingApprovalCount = computed(() => approvalRegister.total);
const failedSyncCount = computed(() => syncRegister.counts.failed ?? 0);
const serviceCount = computed(() => capabilityRegister.counts.services ?? 0);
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
    if (resource === "governedRoles") params.set("summary", "true");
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
const initialTab = route.query.tab;
if (
  typeof initialTab === "string" &&
  datasets.value.some((dataset) => dataset.value === initialTab)
)
  activeDataset.value = initialTab;
const assignmentPreview = ref<EffectiveAccess>();
const assignmentLoadFailed = ref(false);
let previewRevision = 0;
watch(
  assignmentForm,
  () => {
    assignmentPreview.value = undefined;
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
watch(
  () => [assignmentForm.principalType, principalReference()],
  ([type, reference], previous) => {
    assignmentRegister.reset({});
    assignmentLoadFailed.value = false;
    if (
      previous[1] &&
      (previous[0] !== type || type === "USER") &&
      activeDataset.value === "assignments"
    )
      clearRequestedRole();
    if (type === "USER" && reference) void loadAssignments();
  },
);
watch(
  () => route.query.userId,
  (id) => {
    if (!canAssign.value || typeof id !== "string" || !id) return;
    activeDataset.value = "assignments";
    assignmentForm.principalType = "USER";
    assignmentForm.userId = id;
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
  if (assignmentForm.principalType === "GROUP" && !principalReference().startsWith("/"))
    return "Enter the full group path starting with /.";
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
onMounted(loadWorkspace);

async function loadWorkspace() {
  loading.value = true;
  try {
    await Promise.all([
      canViewCapabilities.value && capabilityRegister.load(),
      canViewRoles.value && roleRegister.load(),
      canApprove.value && approvalRegister.load(),
      canSync.value && syncRegister.load(),
    ]);
    if (!datasets.value.some((dataset) => dataset.value === activeDataset.value)) {
      activeDataset.value = datasets.value[0]?.value ?? "capabilities";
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
    grants: [{ capabilityCode: "", scopeSlotKey: "institution" }],
  });
}

function openRoleCreation() {
  editRequest++;
  editingRoleBundleId.value = null;
  resetRoleForm();
  roleDrawerOpen.value = true;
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
    })),
  });
  roleDrawerOpen.value = true;
}

function addScopeSlot() {
  roleForm.scopeSlots.push({
    slotKey: "",
    scopeType: "ACADEMIC_UNIT",
    required: true,
    description: "",
  });
}

function removeScopeSlot(index: number) {
  if (roleForm.scopeSlots.length === 1) return;
  const [removed] = roleForm.scopeSlots.splice(index, 1);
  roleForm.grants = roleForm.grants.filter((grant) => grant.scopeSlotKey !== removed?.slotKey);
}

function addCapabilityGrant() {
  roleForm.grants.push({
    capabilityCode: "",
    scopeSlotKey: roleForm.scopeSlots[0]?.slotKey ?? "",
  });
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
    ...added.map((capability) => ({ capabilityCode: capability.code, scopeSlotKey: slotKey })),
  ];
  if (!roleForm.grants.length) roleForm.grants.push({ capabilityCode: "", scopeSlotKey: slotKey });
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

function removeCapabilityGrant(index: number) {
  if (roleForm.grants.length > 1) roleForm.grants.splice(index, 1);
}

async function saveRole() {
  if (
    !roleForm.name.trim() ||
    !roleForm.changeSummary.trim() ||
    roleForm.scopeSlots.some((slot) => !slot.slotKey.trim()) ||
    roleForm.grants.some((grant) => !grant.capabilityCode || !grant.scopeSlotKey)
  ) {
    await showError(
      "Complete the role definition",
      "A name, change summary, scopes, and capabilities are required.",
    );
    return;
  }
  saving.value = true;
  try {
    const body = {
      ...(editingRoleBundleId.value
        ? {}
        : {
            code: normalizeCode(roleForm.code),
            name: roleForm.name.trim(),
            description: roleForm.description.trim(),
          }),
      changeSummary: roleForm.changeSummary.trim(),
      scopeSlots: roleForm.scopeSlots.map((slot) => ({
        slotKey: normalizeSlotKey(slot.slotKey),
        scopeType: slot.scopeType,
        required: slot.required,
        description: slot.description?.trim() || null,
      })),
      grants: roleForm.grants.map((grant) => ({
        capabilityCode: grant.capabilityCode,
        scopeSlotKey: normalizeSlotKey(grant.scopeSlotKey),
      })),
    };
    const path = editingRoleBundleId.value
      ? `/api/core/authorization/roles/${editingRoleBundleId.value}/versions`
      : "/api/core/authorization/roles";
    await api.request(path, { method: "POST", body });
    roleDrawerOpen.value = false;
    await showSuccess(
      editingRoleBundleId.value ? "Draft role version created" : "Draft role bundle created",
      "Submit the draft for approval when the definition is ready for review.",
    );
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
        ? "Confirm the scope, capabilities, principal, dates, and segregation-of-duties warnings."
        : "The maker will need to submit a corrected request.",
    confirmButtonText: approved ? "Approve change" : "Reject change",
    destructive: !approved,
  });
  if (!confirmed) return;
  await perform(
    approval.id,
    () =>
      api.request(`/api/core/authorization/approvals/${approval.id}/decision`, {
        method: "POST",
        body: {
          approved,
          comment: selfDecision
            ? "Sysadmin decision on own authorization request."
            : "Reviewed in the authorization governance workspace.",
        },
      }),
    approved ? "Authorization change approved" : "Authorization change rejected",
  );
}

function principalReference() {
  return assignmentForm.principalType === "USER"
    ? assignmentForm.userId
    : assignmentForm.groupPath.trim();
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

async function previewAssignment() {
  if (
    assignmentForm.principalType !== "USER" ||
    !assignmentForm.userId ||
    !selectedAssignmentVersion.value
  ) {
    await showError(
      "Choose a user and role",
      "Effective-access preview requires a Core user. Group assignments can be inspected after approval through a group member.",
    );
    return;
  }
  if (assignmentIssue.value) return showError("Check role assignment", assignmentIssue.value);
  const ticket = previewRevision;
  saving.value = true;
  try {
    const result = await api.request<EffectiveAccess>(
      "/api/core/authorization/effective-access/simulations",
      {
        method: "POST",
        body: {
          userId: assignmentForm.userId,
          groups: [],
          roleBundleId: assignmentForm.roleBundleId,
          roleVersionId:
            assignmentForm.versionPolicy === "PINNED" ? assignmentForm.roleVersionId : null,
          scopeBindings: resolvedScopeBindings(),
        },
      },
    );
    if (ticket === previewRevision) assignmentPreview.value = result;
  } catch (error) {
    if (ticket !== previewRevision) return;
    await showError("Effective access could not be previewed", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function requestAssignment() {
  if (!principalReference() || !selectedAssignmentVersion.value) {
    await showError(
      "Choose a principal and role",
      "A user or Keycloak group and a published role bundle are required.",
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
        principalType: assignmentForm.principalType,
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
    await showError("Choose a principal", "Select a user or enter a Keycloak group path first.");
    return;
  }
  try {
    assignmentLoadFailed.value = false;
    assignmentRegister.reset({
      principalType: assignmentForm.principalType,
      principalReference: principalReference(),
    });
    await assignmentRegister.load();
  } catch (error) {
    assignmentLoadFailed.value = true;
    await showError("Assignments could not be loaded", api.errorMessage(error));
  }
}

async function requestRevocation(assignment: Assignment) {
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

async function inspectEffectiveAccess() {
  if (!accessUserId.value) return;
  saving.value = true;
  try {
    effectiveAccess.value = await api.request<EffectiveAccess>(
      `/api/core/authorization/effective-access/${accessUserId.value}`,
    );
  } catch (error) {
    await showError("Effective access could not be loaded", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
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
    .replace(/[^A-Z0-9]+/g, "_");
}

function normalizeSlotKey(value: string) {
  return value
    .trim()
    .replace(/[^A-Za-z0-9]+(.)/g, (_, letter: string) => letter.toUpperCase())
    .replace(/^[A-Z]/, (letter) => letter.toLowerCase());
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
      <UDashboardNavbar title="Roles and access governance">
        <template #right>
          <UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="loadWorkspace"
          />
          <UButton
            v-if="canManageRoles"
            label="Create role bundle"
            icon="i-lucide-plus"
            color="primary"
            @click="openRoleCreation"
          />
        </template>
      </UDashboardNavbar>
    </template>

    <template #body>
      <div class="min-w-0 space-y-3">
        <dl class="emhare-register-counts">
          <div>
            <dt>Role bundles</dt>
            <dd>{{ roleRegister.total }}</dd>
          </div>
          <div>
            <dt>Assignable capabilities</dt>
            <dd>{{ capabilityRegister.counts.assignable ?? 0 }}</dd>
          </div>
          <div>
            <dt>Publishing services</dt>
            <dd>{{ serviceCount }}</dd>
          </div>
          <div>
            <dt>Awaiting checker</dt>
            <dd>{{ pendingApprovalCount }}</dd>
          </div>
          <div>
            <dt>Sync attention</dt>
            <dd :class="failedSyncCount ? 'text-error' : 'text-success'">{{ failedSyncCount }}</dd>
          </div>
        </dl>

        <UTabs
          v-model="activeDataset"
          :items="datasets"
          :content="false"
          color="primary"
          variant="pill"
        />

        <form
          v-if="
            currentRegister &&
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
          <div class="flex flex-wrap items-center justify-between gap-3 border-b border-muted p-4">
            <div>
              <p class="text-xs uppercase text-primary">Reusable governed definitions</p>
              <h2 class="mt-1 text-lg font-semibold">Versioned role bundles</h2>
            </div>
            <p class="max-w-2xl text-sm text-muted">
              Floating assignments follow the next approved version. Pinned assignments retain their
              selected published version.
            </p>
          </div>

          <div class="divide-y divide-muted">
            <article v-for="role in roles" :key="role.id" class="p-4">
              <div class="flex flex-wrap items-start justify-between gap-4">
                <div class="min-w-0 flex-1">
                  <div class="flex flex-wrap items-center gap-2">
                    <p class="font-mono text-xs text-primary">
                      <EmhareCompactRecordLink kind="authorization-roles" :record-id="role.id">
                        {{ role.code }}
                      </EmhareCompactRecordLink>
                    </p>
                    <UBadge
                      :label="title(role.status)"
                      :color="statusColour(role.status)"
                      variant="subtle"
                    /><UBadge
                      v-if="role.systemManaged"
                      label="Migrated system role"
                      color="neutral"
                      variant="outline"
                    />
                  </div>
                  <h3 class="mt-1 font-semibold">{{ role.name }}</h3>
                  <p class="mt-1 text-sm text-muted">
                    {{ role.description || "No purpose recorded." }}
                  </p>
                </div>
                <UButton
                  :label="expandedRoleId === role.id ? 'Hide versions' : 'View versions'"
                  :aria-expanded="expandedRoleId === role.id"
                  color="neutral"
                  variant="outline"
                  size="sm"
                  @click="toggleHistory(role)"
                />
                <UButton
                  v-if="canManageRoles"
                  label="Create next version"
                  icon="i-lucide-copy-plus"
                  size="sm"
                  color="neutral"
                  variant="outline"
                  @click="openRoleVersion(role)"
                />
              </div>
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
                  <UButton label="Search versions" type="submit" :loading="versionRegister.busy" />
                  <UPagination
                    v-if="versionRegister.total > versionRegister.query.size"
                    :total="versionRegister.total"
                    :page="versionRegister.query.page"
                    :items-per-page="versionRegister.query.size"
                    @update:page="versionRegister.change($event)"
                  />
                </form>
                <p v-if="!versionRegister.busy && !versions.length" class="mt-3 text-sm text-muted">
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
                        {{ permissions.grants.length }} capabilities ·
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
                          permissions?.id === version.id ? 'Hide permissions' : 'View permissions'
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
            </article>
            <p v-if="!roles.length" class="p-8 text-center text-sm text-muted">
              Create the first capability-based role bundle.
            </p>
          </div>
        </UCard>

        <div
          v-if="activeDataset === 'assignments'"
          class="grid gap-5 xl:grid-cols-[minmax(0,1.1fr)_minmax(360px,0.9fr)]"
        >
          <UCard>
            <template #header
              ><div>
                <p class="text-xs uppercase text-primary">Published roles</p>
                <h2 class="mt-1 text-lg font-semibold">Assign a role</h2>
                <p class="mt-1 text-sm text-muted">
                  Select a user or group, then choose a role and where it applies. Access starts
                  after approval.
                </p>
              </div></template
            >
            <div class="grid gap-4 sm:grid-cols-2">
              <UFormField label="Assign to" required
                ><USelect
                  v-model="assignmentForm.principalType"
                  :items="principalTypeItems"
                  class="w-full"
              /></UFormField>
              <UFormField v-if="assignmentForm.principalType === 'USER'" label="User" required
                ><EmhareRemoteSelect
                  aria-label="User"
                  v-model="assignmentForm.userId"
                  resource="userPrincipals"
                  placeholder="Search by name or email"
                  class="w-full"
              /></UFormField>
              <UFormField
                v-else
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
                v-if="assignmentForm.principalType === 'GROUP' || assignmentLoadFailed"
                label="Review assignments"
                color="neutral"
                variant="outline"
                @click="loadAssignments"
              /><UButton
                v-if="assignmentForm.principalType === 'USER'"
                label="Preview effective access"
                icon="i-lucide-scan-search"
                color="neutral"
                variant="outline"
                :loading="saving"
                @click="previewAssignment"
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
                <p class="text-xs uppercase text-primary">Selected account</p>
                <h2 class="mt-1 text-lg font-semibold">Role assignments</h2>
                <p class="mt-1 text-sm text-muted">
                  Direct assignments only. Group membership and legacy grants may also provide
                  access.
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
                  v-if="assignment.status === 'ACTIVE'"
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
                        ? "Choose a user or group to see their roles."
                        : assignmentForm.principalType === "GROUP" && !assignmentRegister.total
                          ? "Use Review assignments to check this group."
                          : "No matching role assignments."
                }}
              </p>
            </div>
          </UCard>
          <UCard v-if="assignmentPreview" class="xl:col-span-2">
            <template #header
              ><div>
                <p class="text-xs uppercase text-primary">Before approval</p>
                <h2 class="mt-1 text-lg font-semibold">Effective-access preview</h2>
              </div></template
            >
            <UAlert
              v-if="assignmentPreview?.conflicts.length"
              color="warning"
              variant="soft"
              title="Segregation-of-duties warning"
              :description="
                assignmentPreview.conflicts.map((conflict) => conflict.message).join(' ')
              "
            />
            <div class="mt-3 space-y-2">
              <div
                v-for="grant in assignmentPreview.grants"
                :key="`${grant.assignmentId}:${grant.capabilityCode}:${grant.scopeId}`"
                class="rounded-md border border-muted p-3"
              >
                <p class="font-mono text-xs text-primary">{{ grant.capabilityCode }}</p>
                <p class="mt-1 text-sm">
                  {{ grant.roleCode }} · {{ title(grant.scopeType)
                  }}<span v-if="grant.scopeId"> · {{ grant.scopeId }}</span>
                </p>
              </div>
              <p class="text-xs text-muted">
                Permission epoch {{ assignmentPreview.permissionEpoch }}
              </p>
            </div>
          </UCard>
        </div>

        <UCard v-if="activeDataset === 'approvals'" :ui="{ body: 'p-0' }">
          <div class="border-b border-muted p-4">
            <p class="text-xs uppercase text-primary">Checker step</p>
            <h2 class="mt-1 text-lg font-semibold">Approval queue</h2>
            <p class="mt-1 text-sm text-muted">
              A Sysadmin may approve or reject their own request. Other makers need a different
              authorised checker.
            </p>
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
                <p class="mt-2 text-sm text-muted">
                  {{
                    Object.entries(approval.requestSnapshot)
                      .map(
                        ([key, value]) =>
                          `${title(key)}: ${typeof value === "object" ? JSON.stringify(value) : value}`,
                      )
                      .join(" · ")
                  }}
                </p>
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
              No authorization changes are awaiting a decision.
            </p>
          </div>
        </UCard>

        <div
          v-if="activeDataset === 'effective'"
          class="grid gap-5 lg:grid-cols-[360px_minmax(0,1fr)]"
        >
          <UCard
            ><template #header
              ><div>
                <p class="text-xs uppercase text-primary">Explainable authorization</p>
                <h2 class="mt-1 text-lg font-semibold">Inspect a user</h2>
              </div></template
            ><UFormField label="User" required
              ><EmhareRemoteSelect
                aria-label="User"
                v-model="accessUserId"
                resource="userPrincipals"
                class="w-full" /></UFormField
            ><UButton
              label="Inspect effective access"
              icon="i-lucide-scan-search"
              class="mt-4 w-full justify-center"
              :loading="saving"
              @click="inspectEffectiveAccess"
          /></UCard>
          <UCard
            ><template #header
              ><div class="flex flex-wrap items-center justify-between gap-3">
                <div>
                  <p class="text-xs uppercase text-primary">Application source of truth</p>
                  <h2 class="mt-1 text-lg font-semibold">Resolved capabilities and scopes</h2>
                </div>
                <UBadge
                  v-if="effectiveAccess"
                  :label="`Permission epoch ${effectiveAccess.permissionEpoch}`"
                  color="primary"
                  variant="subtle"
                /></div></template
            ><UAlert
              v-for="conflict in effectiveAccess?.conflicts ?? []"
              :key="`${conflict.capabilityACode}:${conflict.capabilityBCode}`"
              color="warning"
              variant="soft"
              :title="`${title(conflict.severity)} conflict`"
              :description="conflict.message"
              class="mb-3"
            /><EmharePaginatedCollection
              v-if="effectiveAccess"
              v-slot="{ items: paginatedGrants }"
              :items="effectiveAccess.grants"
              ><div class="grid gap-3 md:grid-cols-2">
                <div
                  v-for="grant in paginatedGrants"
                  :key="`${grant.assignmentId}:${grant.capabilityCode}:${grant.scopeId}`"
                  class="rounded-lg border border-muted p-3"
                >
                  <p class="font-mono text-xs text-primary">{{ grant.capabilityCode }}</p>
                  <p class="mt-1 font-medium">{{ grant.roleCode }}</p>
                  <p class="mt-1 text-xs text-muted">
                    {{ title(grant.scopeType)
                    }}<span v-if="grant.scopeId"> · {{ grant.scopeId }}</span>
                  </p>
                </div>
              </div></EmharePaginatedCollection
            >
            <p v-else class="text-sm text-muted">
              Select a user to see the exact application-owned result used at runtime.
            </p></UCard
          >
        </div>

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
    :title="editingRoleBundleId ? 'Create role version' : 'Create role bundle'"
    description="Compose semantic capabilities under named scopes. The submitted definition is immutable and requires approval."
  >
    <template #body>
      <form id="authorization-role-form" class="space-y-6" @submit.prevent="saveRole">
        <section class="grid gap-4 sm:grid-cols-2">
          <UFormField label="Role code" required
            ><UInput
              v-model="roleForm.code"
              class="w-full"
              placeholder="FACULTY_ADMISSIONS"
              :disabled="Boolean(editingRoleBundleId)"
          /></UFormField>
          <UFormField label="Role name" required
            ><UInput
              v-model="roleForm.name"
              class="w-full"
              placeholder="Faculty admissions"
              :disabled="Boolean(editingRoleBundleId)"
          /></UFormField>
          <UFormField label="Purpose" class="sm:col-span-2"
            ><UTextarea
              v-model="roleForm.description"
              :rows="2"
              class="w-full"
              :disabled="Boolean(editingRoleBundleId)"
          /></UFormField>
          <UFormField label="Change summary" required class="sm:col-span-2"
            ><UTextarea
              v-model="roleForm.changeSummary"
              :rows="2"
              class="w-full"
              placeholder="Explain why this exact access definition is needed."
          /></UFormField>
        </section>

        <section>
          <div class="flex items-center justify-between gap-3">
            <div>
              <h3 class="font-semibold">Named scope slots</h3>
              <p class="text-sm text-muted">
                The role stays reusable; assignment supplies concrete academic units or principals.
              </p>
            </div>
            <UButton
              type="button"
              label="Add scope slot"
              icon="i-lucide-plus"
              size="sm"
              color="neutral"
              variant="outline"
              @click="addScopeSlot"
            />
          </div>
          <div class="mt-3 space-y-3">
            <div
              v-for="(slot, index) in roleForm.scopeSlots"
              :key="index"
              class="grid gap-3 rounded-lg border border-muted p-3 sm:grid-cols-[1fr_1fr_1.4fr_auto]"
            >
              <UFormField label="Scope key" required
                ><UInput v-model="slot.slotKey" class="w-full" placeholder="faculty" /></UFormField
              ><UFormField label="Scope type" required
                ><USelect
                  v-model="slot.scopeType"
                  :items="scopeTypeItems"
                  class="w-full" /></UFormField
              ><UFormField label="Scope purpose"
                ><UInput v-model="slot.description" class="w-full"
              /></UFormField>
              <div class="flex items-end">
                <UButton
                  type="button"
                  label="Remove scope"
                  icon="i-lucide-trash-2"
                  color="error"
                  variant="ghost"
                  :disabled="roleForm.scopeSlots.length === 1"
                  @click="removeScopeSlot(index)"
                />
              </div>
            </div>
          </div>
        </section>

        <section>
          <div class="flex items-center justify-between gap-3">
            <div>
              <h3 class="font-semibold">Capability grants</h3>
              <p class="text-sm text-muted">
                Add a whole service or permission group, or pick single permissions. Each must use a
                compatible named scope.
              </p>
            </div>
            <UButton
              type="button"
              label="Add capability"
              icon="i-lucide-plus"
              size="sm"
              color="neutral"
              variant="outline"
              @click="addCapabilityGrant"
            />
          </div>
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
          <div class="mt-3 space-y-3">
            <div
              v-for="(grant, index) in roleForm.grants"
              :key="index"
              class="grid gap-3 rounded-lg border border-muted p-3 sm:grid-cols-[minmax(0,2fr)_minmax(0,1fr)_auto]"
            >
              <UFormField label="Capability" required
                ><EmhareRemoteSelect
                  aria-label="Capability"
                  class="w-full"
                  v-model="grant.capabilityCode"
                  resource="authorisationCapabilities" /></UFormField
              ><UFormField label="Bound scope" required
                ><USelectMenu
                  role="combobox"
                  value-key="value"
                  aria-label="Bound scope"
                  v-model="grant.scopeSlotKey"
                  :items="roleScopeItems"
                  class="w-full"
              /></UFormField>
              <div class="flex items-end">
                <UButton
                  type="button"
                  label="Remove capability"
                  icon="i-lucide-trash-2"
                  color="error"
                  variant="ghost"
                  :disabled="roleForm.grants.length === 1"
                  @click="removeCapabilityGrant(index)"
                />
              </div>
            </div>
          </div>
        </section>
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
          :label="editingRoleBundleId ? 'Create draft version' : 'Create draft role'"
          icon="i-lucide-save"
          :loading="saving"
        /></div
    ></template>
  </EmhareRecordDrawer>
</template>
