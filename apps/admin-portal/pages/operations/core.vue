<script setup lang="ts">
import { displayPhone, validOptionalPhone } from "@emhare/portal-shell/utils/phone-number";
import { resolveAuditActorNames, resolveActorNamesById } from "../../utils/compact-audit-actors";
import type { RecordAudit } from "@emhare/portal-shell/types/record-audit";
import type { Ref } from "vue";
import EmhareUserEffectiveAccess from "@emhare/portal-shell/components/domain/operations/EmhareUserEffectiveAccess.vue";
import EmhareUserAssignments from "@emhare/portal-shell/components/domain/operations/EmhareUserAssignments.vue";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import {
  registerRecordsById,
  requestRegisterPage,
  type RegisterParams,
} from "@emhare/portal-shell/utils/register-page";
import { columnParameters } from "@emhare/portal-shell/utils/table-records";
import { useDeletedRegisterRecords } from "@emhare/portal-shell/composables/useDeletedRegisterRecords";
import { admissionsTaskPermissions } from "../../composables/useOperationsAccess";
import {
  defaultBindings,
  missingUnit,
  publishedRoleLabel,
  sameBindings,
  type PublishedRoleVersion,
  type UserRoleChanges,
} from "@emhare/portal-shell/utils/role-assignment";

definePageMeta({
  layout: "dashboard",
  requiredAnyPermissions: [
    "CORE_INSTITUTION_MANAGE",
    "CORE_USER_MANAGE",
    "CORE_REFERENCE_MANAGE",
    "ADMISSIONS_SETUP_MANAGE",
    "CORE_AUDIT_READ",
    "CORE_WORKFLOW_MANAGE",
    "CORE_WORKFLOW_TASK",
    ...admissionsTaskPermissions,
  ],
});

type TableState = {
  filters?: import("@emhare/portal-shell/types/emhare-ui").EmhareDataTableFilter[];
  page: number;
  pageSize: number;
  search?: string;
  sort?: Array<{ key: string; direction: "asc" | "desc" }>;
  selectedKeys?: Array<string | number>;
  visibleColumns?: string[];
};

type CoreUser = {
  id: string;
  keycloakUserId?: string;
  username: string;
  email: string;
  phoneNumber?: string;
  displayName: string;
  status: string;
  lastLoginAt?: string;
};

type ProvisionedUserAccess = {
  user: CoreUser;
  roleAssignments: Array<{ status: string }>;
  keycloakIdentityCreated: boolean;
  temporaryPassword?: string;
};

type UserAccessDraft = {
  key: string;
  roleId: string;
  name: string;
  version?: PublishedRoleVersion;
  loading: boolean;
  bindings: Record<string, string>;
  units: Record<string, string>;
  revision: number;
};

type InstitutionProfile = {
  id?: string;
  code: string;
  name: string;
  legalName: string;
  registrarName: string;
  defaultCurrencyCode: string;
  countryCode: string;
  timezone: string;
  contactDetailsJson?: string;
  brandingJson?: string;
  bankDetailsJson?: string;
  legacyCode?: string;
};

type ProfileBankAccount = {
  currencyCode: "USD" | "ZWG";
  bankName: string;
  branchName: string;
  accountName: string;
  accountNumber: string;
  branchSortCode: string;
  swiftCode: string;
  paymentReferenceInstructions: string;
};

type CoreStatistics = {
  userCount: number;
  roleCount: number;
  permissionCount: number;
  lookupSetCount: number;
};

type UploadedDocumentSummary = {
  id: string;
  ownerType: string;
  ownerId: string;
  documentTypeCode: string;
  originalFileName: string;
  mimeType: string;
  fileSizeBytes: number;
  uploadedAt: string;
};

type UploadedDocumentDownload = {
  documentId: string;
  originalFileName: string;
  mimeType: string;
  downloadUrl: string;
  expiresAt: string;
};

type Country = {
  id: string;
  iso2Code: string;
  iso3Code: string;
  name: string;
  nationalityName: string;
};

type LookupSet = {
  id: string;
  code: string;
  name: string;
  description?: string;
};

type LookupValue = {
  id: string;
  lookupSetId: string;
  lookupSetCode: string;
  code: string;
  name: string;
  sortOrder: number;
  active: boolean;
};

type QualificationSubjectReference = {
  id: string;
  code: string;
  name: string;
  subjectGroupCode: string;
  scienceSubject: boolean;
  mathematicsSubject: boolean;
  englishSubject: boolean;
  active: boolean;
  version: number;
};

type QualificationGradeReference = {
  id: string;
  grade: string;
  points?: number | null;
  pass: boolean;
  sortOrder: number;
  version: number;
};

type LoginEvent = {
  id: string;
  userId?: string;
  keycloakUserId?: string;
  username?: string;
  email?: string;
  occurredAt: string;
  ipAddress?: string;
  userAgent?: string;
  outcome: string;
};

type AuditEvent = {
  id: string;
  actorUserId?: string;
  eventType: string;
  subjectType: string;
  subjectId?: string;
  summary: string;
  beforeJson?: string;
  afterJson?: string;
  occurredAt: string;
};

type CoreOperationalReport = {
  generatedAt: string;
  inventory: CoreStatistics;
  loginSessionsLast24Hours: number;
  auditEventsLast24Hours: number;
};

type WorkflowDecision = {
  id: string;
  decisionCode: string;
  comment: string;
  actorUserId: string;
  actorName: string;
  decidedAt: string;
};

type WorkflowTask = {
  id: string;
  workflowInstanceId: string;
  workflowCode: string;
  subjectType: string;
  subjectId: string;
  subjectReference: string;
  taskReference: string;
  title: string;
  description: string;
  assigneeType: "USER" | "ROLE";
  assignedUserId?: string;
  assignedUserName?: string;
  assignedRoleId?: string;
  assignedRoleName?: string;
  scopeType: "INSTITUTION" | "ACADEMIC_UNIT";
  academicUnitId?: string;
  status: "OPEN" | "CLAIMED" | "COMPLETED" | "CANCELLED";
  dueAt?: string;
  claimedByUserId?: string;
  claimedByUserName?: string;
  claimedAt?: string;
  completedByUserId?: string;
  completedByUserName?: string;
  completedAt?: string;
  version: number;
  decisions: WorkflowDecision[];
};

type CoreDrawer =
  | "profile"
  | "user"
  | "country"
  | "lookup-value"
  | "exam-body"
  | "qualification-subject"
  | "qualification-grade"
  | "workflow-task";

const api = useEmhareApi();
const auth = useEmhareAuth();
const route = useRoute();
const { confirmAction, showSuccess, showError } = useEmhareConfirm();
const academicSetup = useAcademicSetup();

const coreWorkspaceTabs = [
  {
    id: "profile",
    label: "Institution Profile",
    icon: "i-lucide-building-2",
    requiredPermissions: ["CORE_INSTITUTION_MANAGE"],
  },
  {
    id: "users",
    label: "Users",
    icon: "i-lucide-users",
    requiredPermissions: ["CORE_USER_MANAGE"],
  },
  {
    id: "workflow",
    label: "Workflow Tasks",
    icon: "i-lucide-list-todo",
    requiredPermissions: [
      "CORE_WORKFLOW_MANAGE",
      "CORE_WORKFLOW_TASK",
      ...admissionsTaskPermissions,
    ],
  },
  {
    id: "reference",
    label: "Reference Data",
    icon: "i-lucide-list-checks",
    requiredPermissions: ["CORE_REFERENCE_MANAGE", "ADMISSIONS_SETUP_MANAGE"],
  },
  {
    id: "audit",
    label: "Audit & Reports",
    icon: "i-lucide-clipboard-list",
    requiredPermissions: ["CORE_AUDIT_READ"],
  },
];
const tabs = computed(() =>
  coreWorkspaceTabs.filter((tab) => tab.requiredPermissions.some(auth.hasPermission)),
);

const canManageLookups = computed(() => auth.hasPermission("CORE_REFERENCE_MANAGE"));
const categoryNames: Record<string, string> = {
  APPLICANT_CATEGORIES: "applicant category",
  DISABILITY_STATUSES: "disability status",
  DOCUMENT_TYPES: "document type",
  GENDERS: "gender",
  MARITAL_STATUSES: "marital status",
  NEXT_OF_KIN_RELATIONSHIPS: "next of kin relationship",
  TITLES: "title",
};
const referenceDatasets = computed(() => [
  ...(canManageLookups.value
    ? [
        { label: "Countries", value: "countries", icon: "i-lucide-globe" },
        ...lookupSets.value.map(({ name, id }) => ({
          label: name,
          value: id,
          icon: "i-lucide-list-checks",
        })),
      ].sort((left, right) => left.label.localeCompare(right.label))
    : []),
  ...(auth.hasPermission("ADMISSIONS_SETUP_MANAGE")
    ? [
        { label: "Examination bodies", value: "exam-bodies", icon: "i-lucide-building-2" },
        { label: "O Level subjects", value: "o-level-subjects", icon: "i-lucide-book-open" },
        { label: "A Level subjects", value: "a-level-subjects", icon: "i-lucide-book-open" },
        { label: "O Level grades", value: "o-level-grades", icon: "i-lucide-graduation-cap" },
        { label: "A Level grades", value: "a-level-grades", icon: "i-lucide-graduation-cap" },
      ]
    : []),
]);
const activeReferenceDataset = ref(canManageLookups.value ? "countries" : "exam-bodies");
const auditPanel = ref("activity");
const auditPanels = [
  { label: "Core activity", value: "activity", icon: "i-lucide-activity" },
  { label: "Login sessions", value: "logins", icon: "i-lucide-log-in" },
];
const canReadCoreTasks = computed(
  () => auth.hasPermission("CORE_WORKFLOW_MANAGE") || auth.hasPermission("CORE_WORKFLOW_TASK"),
);
const canReadAdmissionsTasks = computed(() => admissionsTaskPermissions.some(auth.hasPermission));
const workflowTaskEndpoint = computed(() =>
  auth.hasPermission("CORE_WORKFLOW_MANAGE") ? "workflowTasks" : "myWorkflowTasks",
);

const workflowPanel = ref(canReadCoreTasks.value ? "core" : "admissions");
const workflowPanels = [
  { label: "Core tasks", value: "core", icon: "i-lucide-list-checks" },
  { label: "Admissions tasks", value: "admissions", icon: "i-lucide-graduation-cap" },
];
const requestedWorkspaceTab = typeof route.query.tab === "string" ? route.query.tab : "";
const activeTab = ref(
  tabs.value.some((tab) => tab.id === requestedWorkspaceTab)
    ? requestedWorkspaceTab
    : (tabs.value[0]?.id ?? "profile"),
);
const loading = ref(false);
const error = ref("");
const drawerOpen = ref(false);
const drawerSaving = ref(false);
const drawerKind = ref<CoreDrawer | null>(null);

const users = ref<CoreUser[]>([]);
const countries = ref<Country[]>([]);
const lookupSets = ref<LookupSet[]>([]);
const lookupValues = ref<LookupValue[]>([]);
const oLevelSubjects = ref<QualificationSubjectReference[]>([]);
const aLevelSubjects = ref<QualificationSubjectReference[]>([]);
const oLevelGrades = ref<QualificationGradeReference[]>([]);
const aLevelGrades = ref<QualificationGradeReference[]>([]);
const loginEvents = ref<LoginEvent[]>([]);
const auditEvents = ref<AuditEvent[]>([]);
const operationalReport = ref<CoreOperationalReport>({
  generatedAt: "",
  inventory: {
    userCount: 0,
    roleCount: 0,
    permissionCount: 0,
    lookupSetCount: 0,
  },
  auditEventsLast24Hours: 0,
  loginSessionsLast24Hours: 0,
});
const workflowTasks = ref<WorkflowTask[]>([]);
const selectedWorkflowTask = ref<WorkflowTask | null>(null);

const selectedCategory = computed(() =>
  lookupSets.value.find(({ id }) => id === activeReferenceDataset.value),
);
const selectedLookupSetId = computed(() => selectedCategory.value?.id);
const entryLabel = computed(() => categoryNames[selectedCategory.value?.code ?? ""] ?? "entry");

const defaultProfile = {
  code: "UZ",
  name: "University of Zimbabwe",
  legalName: "University of Zimbabwe",
  registrarName: "Registrar",
  defaultCurrencyCode: "USD",
  countryCode: "ZW",
  timezone: "Africa/Harare",
  contactDetailsJson: "{}",
  brandingJson: '{"primaryColor":"#001f6e","secondaryColor":"#cb920e"}',
  bankDetailsJson: "{}",
  legacyCode: "UZ",
};
const registrationNumberPaymentInstruction =
  "After accepting this offer, eMhare will generate your registration number. Quote that registration number as the payment reference.";

const institutionProfile = ref<InstitutionProfile>({ ...defaultProfile });
const coreStatistics = ref<CoreStatistics>({
  userCount: 0,
  roleCount: 0,
  permissionCount: 0,
  lookupSetCount: 0,
});
const profileForm = reactive<InstitutionProfile>({ ...defaultProfile });
const profileContactForm = reactive({
  email: "",
  phone: "",
  website: "",
});
const profileBrandingForm = reactive({
  documentHeader: "",
  primaryColor: "#001f6e",
  secondaryColor: "#cb920e",
  logoDocumentId: "",
  registrarSignatureDocumentId: "",
});
const profileBankAccounts = ref<ProfileBankAccount[]>([]);
const profileLogoFile = shallowRef<File | null>(null);
const profileLogoPreviewUrl = ref("");
const storedProfileLogo = ref<UploadedDocumentSummary | null>(null);
const storedProfileLogoUrl = ref("");
const profileLogoLoading = ref(false);
const maximumLogoSizeBytes = 2 * 1024 * 1024;
const profileRegistrarSignatureFile = shallowRef<File | null>(null);
const profileRegistrarSignaturePreviewUrl = ref("");
const storedProfileRegistrarSignature = ref<UploadedDocumentSummary | null>(null);
const storedProfileRegistrarSignatureUrl = ref("");
const profileRegistrarSignatureLoading = ref(false);
const maximumRegistrarSignatureSizeBytes = 2 * 1024 * 1024;
const userForm = reactive({
  id: "",
  username: "",
  email: "",
  phoneNumber: "",
  displayName: "",
  status: "INVITED",
});
const userProvisioningStep = ref("identity");
const userAccessDrafts = ref<UserAccessDraft[]>([]);
const pendingRoles = ref<UserRoleChanges>();
function currentProfile() {
  return {
    displayName: userForm.displayName,
    phoneNumber: userForm.phoneNumber,
    status: userForm.status,
  };
}
let originalProfile = currentProfile();
const canAssignRoles = computed(() => auth.hasPermission("CORE_AUTHORIZATION_ASSIGN"));
const userPanel = ref("roles");
const canReadSessions = computed(() => auth.hasPermission("CORE_AUDIT_READ"));
const userAuditPanel = ref("activity");
const userAuditPanels = [
  { label: "Activity history", value: "activity", icon: "i-lucide-history" },
  { label: "Login sessions", value: "sessions", icon: "i-lucide-log-in" },
];
const userLogins = ref<LoginEvent[]>([]);
const userLoginTableState = ref<TableState>({ page: 1, pageSize: 25 });
const userLoginColumns = [
  { key: "occurredAt", label: "Date and time", sortable: true, frozen: true },
  { key: "outcome", label: "Outcome", sortable: true },
  { key: "ipAddress", label: "IP address", sortable: true },
  { key: "userAgent", label: "Device / browser", sortable: false },
];
function describeLoginAgent(agent: string) {
  const browsers: [RegExp, string][] = [
    [/Edg(?:e|A|iOS)?\//i, "Edge"],
    [/OPR\//i, "Opera"],
    [/(Firefox|FxiOS)\//i, "Firefox"],
    [/(Chrome|CriOS)\//i, "Chrome"],
    [/Safari\//i, "Safari"],
  ];
  const devices: [RegExp, string][] = [
    [/iPhone/i, "iPhone"],
    [/iPad/i, "iPad"],
    [/Android/i, "Android"],
    [/Windows/i, "Windows"],
    [/Macintosh/i, "macOS"],
    [/Linux/i, "Linux"],
  ];
  return (
    [devices, browsers]
      .map((group) => group.find(([pattern]) => pattern.test(agent))?.[1])
      .filter(Boolean)
      .join(" · ") || "Unknown"
  );
}
const canInspectAccess = computed(
  () => canAssignRoles.value || auth.hasPermission("CORE_AUTHORIZATION_ROLE_MANAGE"),
);
const userPanels = computed(() => [
  ...(canAssignRoles.value
    ? [{ label: "Roles", value: "roles", icon: "i-lucide-shield-check" }]
    : []),
  { label: "Effective access", value: "effective", icon: "i-lucide-key-round" },
  { label: "Audit", value: "audit", icon: "i-lucide-history" },
]);
const actorDirectory = {
  currentUser: auth.currentUserProfile?.value?.user,
  canReadDirectory: auth.hasPermission("CORE_AUDIT_READ"),
  lookup: (ids: string[]) =>
    api.request<Record<string, string>>(
      "/api/core/audit-actors?ids=" + encodeURIComponent(ids.join(",")),
    ),
};
const auditActors = ref<Record<string, string>>({});
watch(auditEvents, async (events) => {
  const names = await resolveActorNamesById(
    events.map((event) => event.actorUserId ?? null),
    actorDirectory,
  );
  if (auditEvents.value === events) auditActors.value = names;
});
async function loadUserAuditPage(cursor = "") {
  const id = encodeURIComponent(userForm.id);
  const { audit } = await api.request<{ audit: RecordAudit | null }>(
    `/api/core/compact-records/platform-users/${id}?audit=true` +
      (cursor ? "&auditCursor=" + encodeURIComponent(cursor) : ""),
  );
  if (!audit) return null;
  return { history: audit, actorNames: await resolveAuditActorNames(audit, actorDirectory) };
}
const userAudit = shallowRef<Awaited<ReturnType<typeof loadUserAuditPage>>>();
const auditFailed = ref(false);
const auditRetry = ref(0);
watch([() => userForm.id, userPanel, auditRetry], async ([id, panel], _, onCleanup) => {
  userAudit.value = undefined;
  auditFailed.value = false;
  if (!id || panel !== "audit") return;
  let stale = false;
  onCleanup(() => {
    stale = true;
  });
  try {
    const result = await loadUserAuditPage();
    if (!stale) userAudit.value = result;
  } catch {
    if (!stale) auditFailed.value = true;
  }
});
let userAccessDraftSequence = 0;
const countryForm = reactive({
  id: "",
  iso2Code: "",
  iso3Code: "",
  name: "",
  nationalityName: "",
});
const lookupValueForm = reactive({
  id: "",
  code: "",
  name: "",
  sortOrder: 0,
  active: true,
});
const examBodyForm = reactive({
  id: "",
  code: "",
  name: "",
  countryId: "",
  active: true,
  version: 0,
});
const examBodies = ref<Record<string, unknown>[]>([]);
const examBodyTableState = ref<TableState>({ page: 1, pageSize: 25 });
const examBodyColumns = [
  { key: "code", label: "Code", sortable: true, frozen: true },
  { key: "name", label: "Examination body", sortable: true },
  { key: "active", label: "Status", sortable: true },
];

const qualificationSubjectForm = reactive({
  id: "",
  level: "O_LEVEL",
  code: "",
  name: "",
  subjectGroupCode: "HUMANITIES",
  scienceSubject: false,
  mathematicsSubject: false,
  englishSubject: false,
  active: true,
  version: 0,
});
const qualificationGradeForm = reactive({
  id: "",
  level: "O_LEVEL",
  grade: "",
  points: undefined as number | undefined,
  pass: false,
  sortOrder: 0,
  version: 0,
});
const workflowDecisionForm = reactive({
  decisionCode: "COMPLETED",
  comment: "",
});

const userTableState = ref<TableState>({ page: 1, pageSize: 25 });
const countryTableState = ref<TableState>({ page: 1, pageSize: 25 });
const lookupValueTableState = ref<TableState>({ page: 1, pageSize: 25 });
const oLevelSubjectTableState = ref<TableState>({ page: 1, pageSize: 25 });
const aLevelSubjectTableState = ref<TableState>({ page: 1, pageSize: 25 });
const oLevelGradeTableState = ref<TableState>({ page: 1, pageSize: 25 });
const aLevelGradeTableState = ref<TableState>({ page: 1, pageSize: 25 });
const loginTableState = ref<TableState>({ page: 1, pageSize: 25 });
const auditTableState = ref<TableState>({ page: 1, pageSize: 25 });
const workflowTableState = ref<TableState>({ page: 1, pageSize: 25 });

const userStatuses = ["INVITED", "ACTIVE", "LOCKED", "DISABLED"];
const qualificationSubjectGroups = [
  "ARTS",
  "COMMERCIAL",
  "ENGLISH",
  "HUMANITIES",
  "MATHEMATICS",
  "SCIENCE",
  "TECHNICAL",
];
const userColumns = [
  { key: "displayName", label: "Name", sortable: true, frozen: true },
  { key: "email", label: "Email", sortable: true },
  { key: "phoneNumber", label: "Phone", sortable: true },
  { key: "status", label: "Status", sortable: true },
  { key: "lastLoginAt", label: "Last login", sortable: true },
];

const countryColumns = [
  { key: "name", label: "Country", sortable: true, frozen: true },
  { key: "iso2Code", label: "ISO2", sortable: true },
  { key: "iso3Code", label: "ISO3", sortable: true },
  { key: "nationalityName", label: "Nationality", sortable: true },
];

const lookupValueColumns = [
  { key: "code", label: "Code", sortable: true, frozen: true },
  { key: "name", label: "Name", sortable: true },
  { key: "sortOrder", label: "Sort", sortable: true, align: "right" as const },
  { key: "active", label: "Active", sortable: true },
];

const qualificationSubjectColumns = [
  { key: "code", label: "ZIMSEC code", sortable: true, frozen: true },
  { key: "name", label: "Subject", sortable: true },
  { key: "subjectGroupCode", label: "Group", sortable: true },
  { key: "scienceSubject", label: "Science", sortable: true },
  { key: "mathematicsSubject", label: "Mathematics", sortable: true },
  { key: "englishSubject", label: "English", sortable: true },
  { key: "active", label: "Status", sortable: true },
];

const qualificationGradeColumns = [
  { key: "grade", label: "Grade", sortable: true, frozen: true },
  { key: "points", label: "Points", sortable: true, align: "right" as const },
  { key: "pass", label: "Outcome", sortable: true },
  { key: "sortOrder", label: "Order", sortable: true, align: "right" as const },
];

const loginColumns = [
  { key: "occurredAt", label: "Occurred", sortable: true, frozen: true },
  { key: "email", label: "Email", sortable: true },
  { key: "username", label: "Username", sortable: true },
  { key: "outcome", label: "Outcome", sortable: true },
  { key: "ipAddress", label: "IP address", sortable: true },
];

const auditColumns = [
  { key: "occurredAt", label: "Occurred", sortable: true, frozen: true },
  { key: "summary", label: "Activity", sortable: true },
  { key: "subjectType", label: "Record type", sortable: true },
  { key: "eventType", label: "Event", sortable: true },
  { key: "actorUserId", label: "Actor", sortable: true },
];

const workflowColumns = [
  { key: "taskReference", label: "Task", sortable: true, frozen: true },
  { key: "title", label: "Title", sortable: true },
  { key: "subjectReference", label: "Subject", sortable: true },
  { key: "assignedTo", label: "Assigned to", sortable: true },
  { key: "scopeLabel", label: "Scope", sortable: true },
  { key: "dueAt", label: "Due", sortable: true },
  { key: "status", label: "Status", sortable: true },
];

const baseCurrencyOptions = [{ label: "USD · transaction base currency", value: "USD" }];
const paymentCurrencyOptions = [
  { label: "USD · Nostro account", value: "USD" },
  { label: "ZWG · Local-currency account", value: "ZWG" },
];
const timezoneOptions = [{ label: "Africa/Harare · Zimbabwe", value: "Africa/Harare" }];
const countryLookupSelected = computed(() => activeReferenceDataset.value === "countries");
const referenceArchive = computed(() => {
  if (activeTab.value !== "reference") return undefined;
  if (countryLookupSelected.value) {
    return {
      kind: "countries",
      title: "Deleted countries",
      path: "/api/core/registers/countries?page=0&size=25&deleted=true",
    };
  }
  if (!selectedCategory.value) return undefined;
  return {
    kind: "lookup-values",
    title: "Deleted " + selectedCategory.value.name.toLowerCase(),
    path: `/api/core/registers/lookupValues?page=0&size=25&deleted=true&lookupSetId=${encodeURIComponent(selectedCategory.value.id)}`,
  };
});
type ReferenceArchivePage = { items: (Country | LookupValue)[]; totalElements: number };
const archiveTotal = ref(0);
async function archivePage(page: number, size: number, parameters: Record<string, string>) {
  const [path, query] = referenceArchive.value!.path.split("?");
  const params = new URLSearchParams(query);
  params.set("page", String(page));
  params.set("size", String(size));
  for (const [key, value] of Object.entries(parameters)) params.set(key, value);
  const result = await api.request<ReferenceArchivePage>(`${path}?${params}`);
  return { ...result, items: result.items.map((row) => ({ ...row, deleted: true })) };
}
const archiveTable = computed(() => ({
  totalRecords: archiveTotal.value,
  loadPage: archivePage,
  report: countryLookupSelected.value ? "countries" : "lookupValues",
  reportFilters: {
    deleted: true,
    lookupSetId: countryLookupSelected.value ? undefined : selectedCategory.value?.id,
  },
}));
const {
  status: referenceStatus,
  rows: deletedReferenceRecords,
  loading: referenceArchiveLoading,
  error: referenceArchiveError,
  refresh: refreshReferenceArchive,
} = useDeletedRegisterRecords<Country | LookupValue>(
  () => referenceArchive.value?.path ?? "",
  async (path) => {
    const result = await api.request<ReferenceArchivePage>(path);
    if (path === referenceArchive.value?.path) archiveTotal.value = result.totalElements;
    return result.items;
  },
  api.errorMessage,
);
const referenceArchiveColumns = computed(() => [
  ...(referenceArchive.value?.kind === "countries"
    ? countryColumns
    : lookupValueColumns.filter(({ key }) => key !== "active")
  ).map(({ key, label }) => ({ accessorKey: key, header: label })),
  { accessorKey: "status", header: "Status", enableSorting: false, enableColumnFilter: false },
]);
const userProvisioningSteps = computed(() => [
  {
    id: "identity",
    title: "Identity",
    description: "Profile details",
    icon: "i-lucide-user-round",
    status:
      userProvisioningStep.value === "identity" ? ("current" as const) : ("complete" as const),
    disabled: false,
  },
  {
    id: "access",
    title: "Access roles",
    description: "Permissions and scope",
    icon: "i-lucide-shield-check",
    status:
      userProvisioningStep.value === "access"
        ? ("current" as const)
        : userProvisioningStep.value === "review"
          ? ("complete" as const)
          : ("pending" as const),
    disabled: !userIdentityStepComplete(),
  },
  {
    id: "review",
    title: "Review",
    description: "Confirm access",
    icon: "i-lucide-clipboard-check",
    status: userProvisioningStep.value === "review" ? ("current" as const) : ("pending" as const),
    disabled: !userIdentityStepComplete() || !userAccessStepComplete(),
  },
]);
const userProvisioningSubmitLabel = computed(() => {
  if (userProvisioningStep.value === "identity") return "Continue to access";
  if (userProvisioningStep.value === "access") return "Review profile";
  return "Create user and request access";
});
const activeProfileLogoUrl = computed(
  () => profileLogoPreviewUrl.value || storedProfileLogoUrl.value,
);
const activeProfileRegistrarSignatureUrl = computed(
  () => profileRegistrarSignaturePreviewUrl.value || storedProfileRegistrarSignatureUrl.value,
);
const workflowRows = computed(() =>
  workflowTasks.value.map((task) => ({
    ...task,
    assignedTo: task.assigneeType === "USER" ? task.assignedUserName : task.assignedRoleName,
    scopeLabel:
      task.scopeType === "INSTITUTION"
        ? "Institution-wide"
        : (academicSetup.overview.value?.academicUnits.find(
            (unit) => unit.id === task.academicUnitId,
          )?.name ?? "Academic unit"),
  })),
);

const profileDetails = computed(() => [
  { label: "Institution code", value: institutionProfile.value.code },
  { label: "Operating name", value: institutionProfile.value.name },
  { label: "Legal name", value: institutionProfile.value.legalName },
  { label: "Registrar", value: institutionProfile.value.registrarName },
  {
    label: "Base currency",
    value: institutionProfile.value.defaultCurrencyCode,
  },
  { label: "Country", value: institutionProfile.value.countryCode },
  { label: "Timezone", value: institutionProfile.value.timezone },
  { label: "Legacy code", value: institutionProfile.value.legacyCode },
]);

const drawerTitle = computed(() => {
  switch (drawerKind.value) {
    case "profile":
      return "Edit institution profile";
    case "user":
      return userForm.id ? "Edit user" : "Provision user access";
    case "country":
      return countryForm.id ? "Edit country" : "Create country";
    case "lookup-value":
      return (lookupValueForm.id ? "Edit " : "Create ") + entryLabel.value;
    case "exam-body":
      return examBodyForm.id ? "Edit examination body" : "Create examination body";
    case "qualification-subject":
      return qualificationSubjectForm.id
        ? "Edit qualification subject"
        : "Create qualification subject";
    case "qualification-grade":
      return qualificationGradeForm.id ? "Edit qualification grade" : "Create qualification grade";
    case "workflow-task":
      return selectedWorkflowTask?.value?.taskReference ?? "Workflow task";
    default:
      return "Maintain record";
  }
});

const drawerDescription = computed(() => {
  switch (drawerKind.value) {
    case "profile":
      return "Maintain the single-institution identity and official document defaults.";
    case "user":
      return userForm.id
        ? "Update personal details and account status."
        : "Enter the account details and select published roles.";
    case "country":
      return "Maintain authoritative country and nationality reference data.";
    case "lookup-value":
      return "Only active entries appear in new selections.";
    case "exam-body":
      return "Active examination bodies are available when entering applicant qualifications.";
    case "qualification-subject":
      return "Maintain the subject code, classification, and availability used during applicant qualification capture.";
    case "qualification-grade":
      return "Maintain the grade outcome and points used during eligibility and A Level points calculation.";
    case "workflow-task":
      return "Claim the authorised queue item, then record an immutable decision and evidence comment.";
    default:
      return undefined;
  }
});

const drawerSubmitDisabled = computed(() => {
  switch (drawerKind.value) {
    case "profile":
      return (
        !profileForm.code.trim() ||
        !profileForm.name.trim() ||
        !profileForm.legalName.trim() ||
        !profileForm.registrarName.trim() ||
        !profileForm.defaultCurrencyCode.trim() ||
        !profileForm.countryCode.trim() ||
        !profileForm.timezone.trim() ||
        !validOptionalPhone(profileContactForm.phone) ||
        profileBankAccounts.value.some((account) => !profileBankAccountComplete(account)) ||
        !profileBankAccounts.value.some((account) => account.currencyCode === "USD") ||
        !profileBankAccounts.value.some((account) => account.currencyCode === "ZWG")
      );
    case "user":
      if (!userForm.id) {
        if (userProvisioningStep.value === "identity") {
          return !userIdentityStepComplete();
        }
        if (userProvisioningStep.value === "access") {
          return !userAccessStepComplete();
        }
        return !userIdentityStepComplete() || !userAccessStepComplete();
      }
      return !userIdentityStepComplete() || !!pendingRoles.value?.invalid;
    case "country":
      return (
        !countryForm.iso2Code.trim() ||
        !countryForm.iso3Code.trim() ||
        !countryForm.name.trim() ||
        !countryForm.nationalityName.trim()
      );
    case "lookup-value":
      return (
        !selectedLookupSetId.value || !lookupValueForm.code.trim() || !lookupValueForm.name.trim()
      );
    case "exam-body":
      return !examBodyForm.code.trim() || !examBodyForm.name.trim();
    case "qualification-subject":
      return (
        !qualificationSubjectForm.code.trim() ||
        !qualificationSubjectForm.name.trim() ||
        !qualificationSubjectForm.subjectGroupCode
      );
    case "qualification-grade":
      return !qualificationGradeForm.grade.trim() || qualificationGradeForm.sortOrder < 0;
    case "workflow-task":
      return (
        !selectedWorkflowTask.value ||
        selectedWorkflowTask.value.status === "COMPLETED" ||
        selectedWorkflowTask.value.status === "CANCELLED" ||
        (selectedWorkflowTask.value.status === "CLAIMED" && !workflowDecisionForm.comment.trim())
      );
    default:
      return true;
  }
});

onMounted(() => {
  const query = new URLSearchParams(window.location.search);
  const reference = query.get("reference");
  if (
    query.get("status") === "deleted" &&
    auth.hasPermission("CORE_REFERENCE_MANAGE") &&
    (reference === "countries" || reference === "lookup-values")
  ) {
    activeReferenceDataset.value =
      reference === "countries" ? reference : query.get("lookupSetId") || "countries";
    referenceStatus.value = "deleted";
    if (activeTab.value !== "reference") {
      activeTab.value = "reference";
      return;
    }
  }
  void loadCoreData();
});

onBeforeUnmount(() => {
  cancelCoreTables();
  revokeProfileLogoPreview();
  revokeProfileRegistrarSignaturePreview();
});

watch(
  () => workflowTasks.value.map((row) => row.academicUnitId),
  async (ids) => {
    try {
      await academicSetup.ensureOverview({ academicUnits: ids });
    } catch (error) {
      await showError("Academic units unavailable", api.errorMessage(error));
    }
  },
);
watch(activeTab, () => {
  cancelCoreTables();
  void loadCoreData();
});

watch(activeReferenceDataset, () => {
  if (activeTab.value !== "reference") return;
  if (selectedCategory.value) void lookupValueTable.reset();
  else if (referenceTables[activeReferenceDataset.value]) void refreshReference();
});
watch(auditPanel, () => {
  void activeAuditTable.value.refresh();
});

function parseProfileJson(value?: string) {
  if (!value?.trim()) {
    return {} as Record<string, unknown>;
  }
  try {
    const parsed = JSON.parse(value) as unknown;
    return parsed && typeof parsed === "object" && !Array.isArray(parsed)
      ? (parsed as Record<string, unknown>)
      : {};
  } catch {
    return {} as Record<string, unknown>;
  }
}

function profileJsonString(source: Record<string, unknown>, values: Record<string, string>) {
  const result = { ...source };
  for (const [key, value] of Object.entries(values)) {
    const normalizedValue = value.trim();
    if (normalizedValue) {
      result[key] = normalizedValue;
    } else {
      delete result[key];
    }
  }
  return JSON.stringify(result);
}

function profileJsonValue(source: Record<string, unknown>, key: string) {
  return typeof source[key] === "string" ? String(source[key]) : "";
}

function emptyProfileBankAccount(
  currencyCode: ProfileBankAccount["currencyCode"] = "USD",
): ProfileBankAccount {
  return {
    currencyCode,
    bankName: "",
    branchName: "",
    accountName: "",
    accountNumber: "",
    branchSortCode: "",
    swiftCode: "",
    paymentReferenceInstructions: registrationNumberPaymentInstruction,
  };
}

function parsedProfileBankAccounts(bankDetails: Record<string, unknown>): ProfileBankAccount[] {
  if (Array.isArray(bankDetails.accounts)) {
    const accounts = bankDetails.accounts.flatMap((value) => {
      if (!value || typeof value !== "object" || Array.isArray(value)) {
        return [];
      }
      const account = value as Record<string, unknown>;
      const currencyCode = profileJsonValue(account, "currencyCode").toUpperCase();
      if (currencyCode !== "USD" && currencyCode !== "ZWG") {
        return [];
      }
      return [
        {
          currencyCode,
          bankName: profileJsonValue(account, "bankName"),
          branchName: profileJsonValue(account, "branchName"),
          accountName: profileJsonValue(account, "accountName"),
          accountNumber: profileJsonValue(account, "accountNumber"),
          branchSortCode: profileJsonValue(account, "branchSortCode"),
          swiftCode: profileJsonValue(account, "swiftCode"),
          paymentReferenceInstructions: profileJsonValue(account, "paymentReferenceInstructions"),
        } satisfies ProfileBankAccount,
      ];
    });
    if (accounts.length) {
      return accounts;
    }
  }
  const legacyAccountNumber = profileJsonValue(bankDetails, "accountNumber");
  if (legacyAccountNumber) {
    return [
      {
        currencyCode: "USD",
        bankName: profileJsonValue(bankDetails, "bankName"),
        branchName: profileJsonValue(bankDetails, "branchName"),
        accountName: profileJsonValue(bankDetails, "accountName"),
        accountNumber: legacyAccountNumber,
        branchSortCode: profileJsonValue(bankDetails, "branchSortCode"),
        swiftCode: profileJsonValue(bankDetails, "swiftCode"),
        paymentReferenceInstructions: profileJsonValue(bankDetails, "paymentReferenceInstructions"),
      },
      emptyProfileBankAccount("ZWG"),
    ];
  }
  return [emptyProfileBankAccount("USD"), emptyProfileBankAccount("ZWG")];
}

function profileBankDetailsJson(source: Record<string, unknown>, accounts: ProfileBankAccount[]) {
  const result = { ...source };
  for (const legacyKey of [
    "bankName",
    "branchName",
    "accountName",
    "accountNumber",
    "branchSortCode",
    "swiftCode",
    "paymentReferenceInstructions",
  ]) {
    delete result[legacyKey];
  }
  result.accounts = accounts.map((account) =>
    Object.fromEntries(
      Object.entries(account)
        .map(([key, value]) => [key, value.trim()])
        .filter(([, value]) => Boolean(value)),
    ),
  );
  return JSON.stringify(result);
}

function addProfileBankAccount() {
  const usdCount = profileBankAccounts.value.filter(
    (account) => account.currencyCode === "USD",
  ).length;
  const zwgCount = profileBankAccounts.value.filter(
    (account) => account.currencyCode === "ZWG",
  ).length;
  profileBankAccounts.value.push(emptyProfileBankAccount(usdCount <= zwgCount ? "USD" : "ZWG"));
}

function removeProfileBankAccount(index: number) {
  profileBankAccounts.value.splice(index, 1);
}

function profileBankAccountComplete(account: ProfileBankAccount) {
  return Boolean(account.currencyCode && account.bankName.trim() && account.accountNumber.trim());
}

function resetProfileForm() {
  Object.assign(profileForm, institutionProfile.value);
  const contactDetails = parseProfileJson(institutionProfile.value.contactDetailsJson);
  const branding = parseProfileJson(institutionProfile.value.brandingJson);
  const bankDetails = parseProfileJson(institutionProfile.value.bankDetailsJson);
  Object.assign(profileContactForm, {
    email: profileJsonValue(contactDetails, "email"),
    phone: profileJsonValue(contactDetails, "phone"),
    website: profileJsonValue(contactDetails, "website"),
  });
  Object.assign(profileBrandingForm, {
    documentHeader:
      profileJsonValue(branding, "documentHeader") || institutionProfile.value.legalName,
    primaryColor: profileJsonValue(branding, "primaryColor") || "#001f6e",
    secondaryColor: profileJsonValue(branding, "secondaryColor") || "#cb920e",
    logoDocumentId: profileJsonValue(branding, "logoDocumentId"),
    registrarSignatureDocumentId: profileJsonValue(branding, "registrarSignatureDocumentId"),
  });
  profileBankAccounts.value = parsedProfileBankAccounts(bankDetails);
  profileLogoFile.value = null;
  profileRegistrarSignatureFile.value = null;
  revokeProfileLogoPreview();
  revokeProfileRegistrarSignaturePreview();
}

function revokeProfileLogoPreview() {
  if (profileLogoPreviewUrl.value) {
    URL.revokeObjectURL(profileLogoPreviewUrl.value);
    profileLogoPreviewUrl.value = "";
  }
}

async function loadStoredProfileLogo() {
  storedProfileLogo.value = null;
  storedProfileLogoUrl.value = "";
  const documentId = profileBrandingForm.logoDocumentId;
  if (!documentId) {
    return;
  }
  profileLogoLoading.value = true;
  try {
    const [document, download] = await Promise.all([
      api.request<UploadedDocumentSummary>(`/api/documents/uploads/${documentId}`),
      api.request<UploadedDocumentDownload>(`/api/documents/uploads/${documentId}/download`),
    ]);
    storedProfileLogo.value = document;
    storedProfileLogoUrl.value = download.downloadUrl;
  } catch {
    storedProfileLogo.value = null;
    storedProfileLogoUrl.value = "";
  } finally {
    profileLogoLoading.value = false;
  }
}

async function selectProfileLogo(value: unknown) {
  const file = Array.isArray(value) ? value[0] : value;
  revokeProfileLogoPreview();
  if (!(file instanceof File)) {
    profileLogoFile.value = null;
    return;
  }
  if (!["image/png", "image/jpeg"].includes(file.type)) {
    profileLogoFile.value = null;
    await showError("Logo not accepted", "Choose a genuine PNG or JPEG image.");
    return;
  }
  if (file.size > maximumLogoSizeBytes) {
    profileLogoFile.value = null;
    await showError("Logo is too large", "Choose an image smaller than 2 MB.");
    return;
  }
  profileLogoFile.value = file;
  profileLogoPreviewUrl.value = URL.createObjectURL(file);
}

function removeProfileLogo() {
  profileLogoFile.value = null;
  revokeProfileLogoPreview();
  profileBrandingForm.logoDocumentId = "";
  storedProfileLogo.value = null;
  storedProfileLogoUrl.value = "";
}

function revokeProfileRegistrarSignaturePreview() {
  if (profileRegistrarSignaturePreviewUrl.value) {
    URL.revokeObjectURL(profileRegistrarSignaturePreviewUrl.value);
    profileRegistrarSignaturePreviewUrl.value = "";
  }
}

async function loadStoredProfileRegistrarSignature() {
  storedProfileRegistrarSignature.value = null;
  storedProfileRegistrarSignatureUrl.value = "";
  const documentId = profileBrandingForm.registrarSignatureDocumentId;
  if (!documentId) return;
  profileRegistrarSignatureLoading.value = true;
  try {
    const [document, download] = await Promise.all([
      api.request<UploadedDocumentSummary>(`/api/documents/uploads/${documentId}`),
      api.request<UploadedDocumentDownload>(
        `/api/documents/uploads/${documentId}/download?disposition=inline`,
      ),
    ]);
    storedProfileRegistrarSignature.value = document;
    storedProfileRegistrarSignatureUrl.value = download.downloadUrl;
  } catch {
    storedProfileRegistrarSignature.value = null;
    storedProfileRegistrarSignatureUrl.value = "";
  } finally {
    profileRegistrarSignatureLoading.value = false;
  }
}

async function selectProfileRegistrarSignature(value: unknown) {
  const file = Array.isArray(value) ? value[0] : value;
  revokeProfileRegistrarSignaturePreview();
  if (!(file instanceof File)) {
    profileRegistrarSignatureFile.value = null;
    return;
  }
  if (!["image/png", "image/jpeg"].includes(file.type)) {
    profileRegistrarSignatureFile.value = null;
    await showError("Signature not accepted", "Choose a genuine PNG or JPEG signature image.");
    return;
  }
  if (file.size > maximumRegistrarSignatureSizeBytes) {
    profileRegistrarSignatureFile.value = null;
    await showError("Signature is too large", "Choose a signature image smaller than 2 MB.");
    return;
  }
  profileRegistrarSignatureFile.value = file;
  profileRegistrarSignaturePreviewUrl.value = URL.createObjectURL(file);
}

function removeProfileRegistrarSignature() {
  profileRegistrarSignatureFile.value = null;
  revokeProfileRegistrarSignaturePreview();
  profileBrandingForm.registrarSignatureDocumentId = "";
  storedProfileRegistrarSignature.value = null;
  storedProfileRegistrarSignatureUrl.value = "";
}

function createCoreTable<Row>(
  resource: string,
  title: string,
  state: Ref<TableState>,
  rows: Ref<Row[]>,
  scope: () => RegisterParams | null = () => ({}),
) {
  const counts = ref<Record<string, number>>({});
  const total = ref(0);
  const pending = ref(false);
  let generation = 0;
  let timer: ReturnType<typeof setTimeout>;

  function cancel() {
    generation++;
    clearTimeout(timer);
    pending.value = false;
  }
  async function refresh(): Promise<void> {
    clearTimeout(timer);
    const ticket = ++generation;
    const query = state.value;
    const params = scope();
    if (!params) {
      rows.value = [];
      total.value = 0;
      pending.value = false;
      return;
    }
    pending.value = true;
    try {
      const page = await requestRegisterPage<Row>(api, resource, {
        page: query.page - 1,
        size: query.pageSize,
        search: query.search?.trim(),
        ...columnParameters(query),
        ...params,
      });
      if (ticket !== generation) return;
      rows.value = page.items;
      counts.value = page.counts ?? {};
      total.value = page.totalElements;
      const lastPage = Math.max(1, Math.ceil(page.totalElements / query.pageSize));
      if (query.page > lastPage) {
        state.value = { ...query, page: lastPage };
        await refresh();
      }
    } catch (caught) {
      if (ticket !== generation) return;
      rows.value = [];
      total.value = 0;
      await showError(title + " unavailable", api.errorMessage(caught));
    } finally {
      if (ticket === generation) pending.value = false;
    }
  }
  function change(next: TableState) {
    const previous = state.value;
    state.value = next;
    if (
      previous.search !== next.search ||
      JSON.stringify(previous.filters) !== JSON.stringify(next.filters)
    ) {
      cancel();
      timer = setTimeout(() => void refresh(), 250);
    } else void refresh();
  }
  async function reset() {
    state.value = { page: 1, pageSize: state.value.pageSize };
    rows.value = [];
    await refresh();
  }
  return reactive({ total, pending, cancel, refresh, change, reset, counts });
}

const examBodyTable = createCoreTable(
  "/api/admissions/registers/examBodies",
  "Examination bodies",
  examBodyTableState,
  examBodies,
);

const aLevelSubjectTable = createCoreTable(
  "/api/admissions/registers/subjects",
  "Subjects",
  aLevelSubjectTableState,
  aLevelSubjects,
  () => ({ level: "A_LEVEL" }),
);
const aLevelGradeTable = createCoreTable(
  "/api/admissions/registers/grades",
  "Grades",
  aLevelGradeTableState,
  aLevelGrades,
  () => ({ level: "A_LEVEL" }),
);
const oLevelSubjectTable = createCoreTable(
  "/api/admissions/registers/subjects",
  "Subjects",
  oLevelSubjectTableState,
  oLevelSubjects,
  () => ({ level: "O_LEVEL" }),
);
const oLevelGradeTable = createCoreTable(
  "/api/admissions/registers/grades",
  "Grades",
  oLevelGradeTableState,
  oLevelGrades,
  () => ({ level: "O_LEVEL" }),
);
const userTable = createCoreTable("users", "Users", userTableState, users);
const loginTable = createCoreTable("loginEvents", "Login sessions", loginTableState, loginEvents);
const auditTable = createCoreTable("auditEvents", "Core activity", auditTableState, auditEvents);
const workflowTable = createCoreTable(
  workflowTaskEndpoint.value,
  "Workflow tasks",
  workflowTableState,
  workflowTasks,
);
const countryTable = createCoreTable("countries", "Countries", countryTableState, countries);
const lookupValueTable = createCoreTable(
  "lookupValues",
  "Reference data",
  lookupValueTableState,
  lookupValues,
  () => (selectedLookupSetId.value ? { lookupSetId: selectedLookupSetId.value } : null),
);
const userLoginTable = createCoreTable(
  "/api/core/registers/userLoginEvents",
  "Login sessions",
  userLoginTableState,
  userLogins,
  () =>
    userForm.id &&
    canReadSessions.value &&
    userPanel.value === "audit" &&
    userAuditPanel.value === "sessions"
      ? { userId: userForm.id }
      : null,
);
watch(
  [() => userForm.id, userPanel, userAuditPanel, canReadSessions],
  () => void userLoginTable.reset(),
);
const activeAuditTable = computed(() =>
  auditPanel.value === "activity" ? auditTable : loginTable,
);
const referenceTables: Record<string, typeof countryTable> = {
  countries: countryTable,
  "exam-bodies": examBodyTable,
  "a-level-subjects": aLevelSubjectTable,
  "o-level-subjects": oLevelSubjectTable,
  "o-level-grades": oLevelGradeTable,
  "a-level-grades": aLevelGradeTable,
};
function refreshReference() {
  if (selectedCategory.value) return lookupValueTable.refresh();
  return referenceTables[activeReferenceDataset.value]?.refresh();
}
async function loadReferenceCategories() {
  const page = await requestRegisterPage<LookupSet>(api, "lookupSets", {
    size: Object.keys(categoryNames).length,
    standard: true,
  });
  lookupSets.value = page.items.filter(({ code }) => Object.hasOwn(categoryNames, code));
}
function cancelCoreTables() {
  for (const table of [
    userTable,
    loginTable,
    userLoginTable,
    auditTable,
    workflowTable,
    countryTable,
    lookupValueTable,
    examBodyTable,
    aLevelSubjectTable,
    aLevelGradeTable,
    oLevelSubjectTable,
    oLevelGradeTable,
  ])
    table.cancel();
}
let loadGeneration = 0;
async function loadCoreData() {
  const generation = ++loadGeneration;
  loading.value = true;
  error.value = "";
  try {
    switch (activeTab.value) {
      case "profile": {
        const [profileResult, statisticsResult] = await Promise.all([
          api.request<InstitutionProfile | null>("/api/core/institution-profile"),
          api.request<CoreStatistics>("/api/core/statistics"),
        ]);
        institutionProfile.value = { ...(profileResult ?? defaultProfile) };
        coreStatistics.value = statisticsResult;
        resetProfileForm();
        await Promise.all([loadStoredProfileLogo(), loadStoredProfileRegistrarSignature()]);
        break;
      }
      case "users":
        await userTable.refresh();
        break;
      case "workflow":
        if (canReadCoreTasks.value) await workflowTable.refresh();
        break;
      case "reference": {
        if (canManageLookups.value) await loadReferenceCategories();
        if (generation !== loadGeneration) return;
        await refreshReference();
        break;
      }
      case "audit": {
        const [reportResult] = await Promise.all([
          api.request<CoreOperationalReport>("/api/core/reports/overview"),
          activeAuditTable.value.refresh(),
        ]);
        if (generation !== loadGeneration) return;
        operationalReport.value = reportResult;
        break;
      }
    }
  } catch (caught) {
    if (generation !== loadGeneration) return;
    error.value = api.errorMessage(
      caught,
      `${tabs.value.find((tab) => tab.id === activeTab.value)?.label ?? "Core"} data could not be loaded.`,
    );
    await showError("Workspace could not be loaded", error.value);
  } finally {
    if (generation === loadGeneration) loading.value = false;
  }
}

function openDrawer(kind: CoreDrawer) {
  if (kind === "profile") {
    resetProfileForm();
  }
  drawerKind.value = kind;
  drawerOpen.value = true;
}

function createUser() {
  resetUserForm();
  openDrawer("user");
}

function createUserAccessDraft(): UserAccessDraft {
  userAccessDraftSequence += 1;
  return {
    key: `user-access-${userAccessDraftSequence}`,
    roleId: "",
    name: "",
    loading: false,
    bindings: {},
    units: {},
    revision: 0,
  };
}

function addUserAccessDraft() {
  userAccessDrafts.value.push(createUserAccessDraft());
}

function removeUserAccessDraft(key: string) {
  if (userAccessDrafts.value.length === 1) {
    Object.assign(userAccessDrafts.value[0]!, createUserAccessDraft());
    return;
  }
  userAccessDrafts.value = userAccessDrafts.value.filter((assignment) => assignment.key !== key);
}

function userIdentityStepComplete() {
  return Boolean(
    userForm.email.trim() &&
    userForm.displayName.trim() &&
    validOptionalPhone(userForm.phoneNumber),
  );
}

function selectProvisioningUnit(
  draft: UserAccessDraft,
  key: string,
  unit?: { id: string; name: string },
) {
  if (unit) {
    draft.bindings[key] = unit.id;
    draft.units[key] = unit.name;
  } else {
    delete draft.bindings[key];
    delete draft.units[key];
  }
}

function repeatedAssignment(draft: UserAccessDraft) {
  return userAccessDrafts.value.some(
    (other) =>
      other.key !== draft.key &&
      other.roleId === draft.roleId &&
      sameBindings(other.bindings, draft.bindings),
  );
}

function userAccessStepComplete() {
  return (
    userAccessDrafts.value.length > 0 &&
    userAccessDrafts.value.every(
      (draft) =>
        !!draft.version?.grants.length &&
        !missingUnit(draft.version.scopeSlots, draft.bindings) &&
        !repeatedAssignment(draft),
    )
  );
}

async function updateUserProvisioningRole(
  draft: UserAccessDraft,
  role?: { id: string; name: string },
) {
  const ticket = ++draft.revision;
  draft.roleId = role?.id ?? "";
  draft.name = role?.name ?? "";
  draft.version = undefined;
  draft.bindings = {};
  draft.units = {};
  draft.loading = !!role;
  if (!role) return;
  try {
    const params = new URLSearchParams({
      page: "0",
      size: "1",
      roleId: role.id,
      published: "true",
      detail: "true",
    });
    const result = await api.request<{ items: PublishedRoleVersion[] }>(
      `/api/core/registers/governedRoleVersions?${params}`,
    );
    if (ticket !== draft.revision) return;
    const version = result.items[0];
    if (version?.status !== "PUBLISHED") throw new Error("Select a published role.");
    draft.bindings = defaultBindings(version.scopeSlots);
    draft.version = version;
  } catch (error) {
    if (ticket === draft.revision) await showError("Role unavailable", api.errorMessage(error));
  } finally {
    if (ticket === draft.revision) draft.loading = false;
  }
}

function advanceUserProvisioning() {
  if (userProvisioningStep.value === "identity") {
    userProvisioningStep.value = "access";
  } else if (userProvisioningStep.value === "access") {
    userProvisioningStep.value = "review";
  }
}

function returnToPreviousUserProvisioningStep() {
  if (userProvisioningStep.value === "review") {
    userProvisioningStep.value = "access";
  } else if (userProvisioningStep.value === "access") {
    userProvisioningStep.value = "identity";
  }
}

function createCountry() {
  resetCountryForm();
  openDrawer("country");
}

function createLookupValue() {
  resetLookupValueForm();
  openDrawer("lookup-value");
}

function createQualificationSubject(level: "O_LEVEL" | "A_LEVEL") {
  resetQualificationSubjectForm(level);
  openDrawer("qualification-subject");
}

function createQualificationGrade(level: "O_LEVEL" | "A_LEVEL") {
  resetQualificationGradeForm(level);
  openDrawer("qualification-grade");
}

async function openWorkflowTask(row: Record<string, unknown>) {
  try {
    const detail = await requestRegisterPage<WorkflowTask>(api, workflowTaskEndpoint.value, {
      id: String(row.id),
      size: 1,
    });
    const task = detail.items[0];
    if (!task) throw new Error("This task is no longer available.");
    selectedWorkflowTask.value = task;
  } catch (caught) {
    await showError("Task unavailable", api.errorMessage(caught));
    return;
  }
  Object.assign(workflowDecisionForm, {
    decisionCode: "COMPLETED",
    comment: "",
  });
  openDrawer("workflow-task");
}

function handleDrawerClosed() {
  switch (drawerKind.value) {
    case "profile":
      resetProfileForm();
      void loadStoredProfileLogo();
      break;
    case "user":
      resetUserForm();
      break;
    case "country":
      resetCountryForm();
      break;
    case "lookup-value":
      resetLookupValueForm();
      break;
    case "exam-body":
      resetExamBody();
      break;
    case "qualification-subject":
      resetQualificationSubjectForm();
      break;
    case "qualification-grade":
      resetQualificationGradeForm();
      break;
    case "workflow-task":
      selectedWorkflowTask.value = null;
      Object.assign(workflowDecisionForm, {
        decisionCode: "COMPLETED",
        comment: "",
      });
      break;
  }
  drawerKind.value = null;
}

async function submitDrawer() {
  if (drawerSaving.value || !drawerKind.value || drawerSubmitDisabled.value) {
    return;
  }
  if (drawerKind.value === "user" && !userForm.id && userProvisioningStep.value !== "review") {
    advanceUserProvisioning();
    return;
  }
  drawerSaving.value = true;
  try {
    switch (drawerKind.value) {
      case "profile":
        await saveProfile();
        break;
      case "user":
        await saveUser();
        break;
      case "country":
        await saveCountry();
        break;
      case "lookup-value":
        await saveLookupValue();
        break;
      case "exam-body":
        await saveExamBody();
        break;
      case "qualification-subject":
        await saveQualificationSubject();
        break;
      case "qualification-grade":
        await saveQualificationGrade();
        break;
      case "workflow-task":
        await progressWorkflowTask();
        break;
    }
    drawerOpen.value = false;
  } catch (caught) {
    const message = caught instanceof Error ? caught.message : "The record could not be saved.";
    await showError("Save failed", message);
  } finally {
    drawerSaving.value = false;
  }
}

async function saveProfile() {
  let savedProfile = await api.request<InstitutionProfile>("/api/core/institution-profile", {
    method: "PUT",
    body: profilePayload(),
  });
  let brandingAssetsChanged = false;
  if (profileLogoFile.value) {
    if (!savedProfile.id) {
      throw new Error("The institution profile must be saved before its logo can be uploaded.");
    }
    const logoUpload = new FormData();
    logoUpload.set("ownerType", "INSTITUTION");
    logoUpload.set("ownerId", savedProfile.id);
    logoUpload.set("documentTypeCode", "INSTITUTION_LOGO");
    logoUpload.set("file", profileLogoFile.value);
    const uploadedLogo = await api.request<UploadedDocumentSummary>("/api/documents/uploads", {
      method: "POST",
      body: logoUpload,
    });
    profileBrandingForm.logoDocumentId = uploadedLogo.id;
    brandingAssetsChanged = true;
  }
  if (profileRegistrarSignatureFile.value) {
    if (!savedProfile.id) {
      throw new Error(
        "The institution profile must be saved before its registrar signature can be uploaded.",
      );
    }
    const signatureUpload = new FormData();
    signatureUpload.set("ownerType", "INSTITUTION");
    signatureUpload.set("ownerId", savedProfile.id);
    signatureUpload.set("documentTypeCode", "INSTITUTION_REGISTRAR_SIGNATURE");
    signatureUpload.set("file", profileRegistrarSignatureFile.value);
    const uploadedSignature = await api.request<UploadedDocumentSummary>("/api/documents/uploads", {
      method: "POST",
      body: signatureUpload,
    });
    profileBrandingForm.registrarSignatureDocumentId = uploadedSignature.id;
    brandingAssetsChanged = true;
  }
  if (brandingAssetsChanged) {
    savedProfile = await api.request<InstitutionProfile>("/api/core/institution-profile", {
      method: "PUT",
      body: profilePayload(),
    });
  }
  institutionProfile.value = savedProfile;
  await auth.syncCoreUser();
  profileLogoFile.value = null;
  profileRegistrarSignatureFile.value = null;
  revokeProfileLogoPreview();
  revokeProfileRegistrarSignaturePreview();
  await showSuccess(
    "Institution profile saved",
    profileBrandingForm.logoDocumentId || profileBrandingForm.registrarSignatureDocumentId
      ? "Institution details and brand assets are updated."
      : "Institution details are updated.",
  );
  await loadCoreData();
}

function profilePayload() {
  const existingContactDetails = parseProfileJson(institutionProfile.value.contactDetailsJson);
  const existingBranding = parseProfileJson(institutionProfile.value.brandingJson);
  const existingBankDetails = parseProfileJson(institutionProfile.value.bankDetailsJson);
  return {
    code: profileForm.code,
    name: profileForm.name,
    legalName: profileForm.legalName,
    registrarName: profileForm.registrarName,
    defaultCurrencyCode: profileForm.defaultCurrencyCode,
    countryCode: profileForm.countryCode,
    timezone: profileForm.timezone,
    legacyCode: profileForm.legacyCode,
    contactDetailsJson: profileJsonString(existingContactDetails, {
      email: profileContactForm.email,
      phone: profileContactForm.phone,
      website: profileContactForm.website,
    }),
    brandingJson: profileJsonString(existingBranding, {
      documentHeader: profileBrandingForm.documentHeader,
      primaryColor: profileBrandingForm.primaryColor,
      secondaryColor: profileBrandingForm.secondaryColor,
      logoDocumentId: profileBrandingForm.logoDocumentId,
      registrarSignatureDocumentId: profileBrandingForm.registrarSignatureDocumentId,
    }),
    bankDetailsJson: profileBankDetailsJson(existingBankDetails, profileBankAccounts.value),
  };
}

async function saveUser() {
  const editingExistingUser = Boolean(userForm.id);
  const emailUsername = userForm.email.trim().toLowerCase();
  const body = {
    username: emailUsername,
    email: emailUsername,
    displayName: userForm.displayName,
    phoneNumber: userForm.phoneNumber,
    status: userForm.status,
  };
  const changes = pendingRoles.value;
  const submitRoles =
    editingExistingUser &&
    canAssignRoles.value &&
    changes &&
    (changes.selections.length || changes.removals.length || changes.originalRemovals?.length);
  if (submitRoles && changes) {
    const profile = currentProfile();
    await api.request(`/api/core/users/${userForm.id}/access-changes`, {
      method: "POST",
      body: {
        profile:
          profile.displayName === originalProfile.displayName &&
          profile.phoneNumber === originalProfile.phoneNumber &&
          profile.status === originalProfile.status
            ? null
            : profile,
        changes: {
          selections: changes.selections,
          removals: changes.removals,
          originalRemovals: changes.originalRemovals,
        },
      },
    });
  } else if (userForm.id) {
    await api.request(`/api/core/users/${userForm.id}`, {
      method: "PUT",
      body,
    });
  } else {
    const provisionedAccess = await api.request<ProvisionedUserAccess>(
      "/api/core/users/provisioned-access",
      {
        method: "POST",
        body: {
          username: emailUsername,
          email: emailUsername,
          displayName: userForm.displayName,
          phoneNumber: userForm.phoneNumber,
          roleAssignments: userAccessDrafts.value.map((assignment) => ({
            roleId: assignment.roleId,
            scopeBindings: assignment.bindings,
          })),
        },
      },
    );
    const pending = provisionedAccess.roleAssignments.some(
      (assignment) => assignment.status === "PENDING_APPROVAL",
    );
    await showSuccess(
      provisionedAccess.keycloakIdentityCreated ? "User provisioned" : "User access linked",
      [
        pending
          ? "Role requests are awaiting approval in Roles & Permissions."
          : "The requested roles are active.",
        provisionedAccess.temporaryPassword
          ? `Sign in with ${provisionedAccess.user.email}. Temporary password: ${provisionedAccess.temporaryPassword} The user must change it at first sign-in.`
          : "",
      ]
        .join(" ")
        .trim(),
    );
  }
  resetUserForm();
  if (submitRoles && auth.isSystemAdministrator.value) {
    const review = await confirmAction({
      title: "Role changes pending approval",
      text: "Portal access updates automatically when approved roles take effect.",
      icon: "info",
      confirmButtonText: "Review requests",
      cancelButtonText: "Close",
    });
    if (review) {
      await navigateTo("/operations/authorization?tab=approvals");
      return;
    }
  } else if (editingExistingUser) {
    await showSuccess(
      submitRoles ? "Role changes pending approval" : "User saved",
      submitRoles
        ? "Portal access updates automatically when approved roles take effect."
        : "The Core user catalogue is updated.",
    );
  }
  await loadCoreData();
}

function editUser(row: Record<string, unknown>, panel = "roles") {
  userAuditPanel.value = "activity";
  userPanel.value = canAssignRoles.value
    ? panel
    : canInspectAccess.value && panel === "roles"
      ? "effective"
      : "audit";
  Object.assign(userForm, {
    id: row.id,
    username: row.username,
    email: row.email,
    phoneNumber: row.phoneNumber ?? "",
    displayName: row.displayName,
    status: row.status,
  });
  originalProfile = currentProfile();
  pendingRoles.value = undefined;
  activeTab.value = "users";
  openDrawer("user");
}

async function disableUser(row: Record<string, unknown>) {
  if (
    !(await confirmAction({
      title: "Disable user?",
      text: `Disable ${row.displayName}?`,
      confirmButtonText: "Disable user",
      destructive: true,
    }))
  ) {
    return;
  }
  await api.request(`/api/core/users/${row.id}`, { method: "DELETE" });
  await showSuccess("User disabled", "The user was soft-deleted and marked disabled.");
  await loadCoreData();
}

function resetUserForm() {
  userAuditPanel.value = "activity";
  userPanel.value = "roles";
  pendingRoles.value = undefined;
  Object.assign(userForm, {
    id: "",
    username: "",
    email: "",
    phoneNumber: "",
    displayName: "",
    status: "INVITED",
  });
  userProvisioningStep.value = "identity";
  userAccessDrafts.value = [createUserAccessDraft()];
}

async function saveCountry() {
  await api.request("/api/core/countries", {
    method: "POST",
    body: { ...countryForm },
  });
  resetCountryForm();
  await showSuccess("Country saved", "Reference country data is updated.");
  await loadCoreData();
}

function editCountry(row: Record<string, unknown>) {
  Object.assign(countryForm, row);
  openDrawer("country");
}

async function deleteCountry(row: Record<string, unknown>) {
  if (
    !(await confirmAction({
      title: "Delete country?",
      text: String(row.name),
      confirmButtonText: "Delete country",
      destructive: true,
    }))
  ) {
    return;
  }
  await api.request(`/api/core/countries/${row.id}`, { method: "DELETE" });
  await loadCoreData();
  refreshReferenceArchive();
}

function resetCountryForm() {
  Object.assign(countryForm, {
    id: "",
    iso2Code: "",
    iso3Code: "",
    name: "",
    nationalityName: "",
  });
}

async function saveLookupValue() {
  if (!selectedLookupSetId.value) {
    return;
  }
  await api.request(`/api/core/lookup-sets/${selectedLookupSetId.value}/values`, {
    method: "POST",
    body: { ...lookupValueForm },
  });
  resetLookupValueForm();
  await lookupValueTable.refresh();
  await showSuccess("Entry saved", selectedCategory.value!.name + " updated.");
}

async function progressWorkflowTask() {
  const task = selectedWorkflowTask.value;
  if (!task) return;
  if (task.status === "OPEN") {
    await api.request(`/api/core/workflows/tasks/${task.id}/claim`, {
      method: "POST",
      body: { expectedVersion: task.version },
    });
    await showSuccess(
      "Workflow task claimed",
      `${task.taskReference} is now reserved for your decision.`,
    );
  } else if (task.status === "CLAIMED") {
    await api.request(`/api/core/workflows/tasks/${task.id}/decision`, {
      method: "POST",
      body: {
        expectedVersion: task.version,
        decisionCode: workflowDecisionForm.decisionCode,
        comment: workflowDecisionForm.comment.trim(),
      },
    });
    await showSuccess(
      "Workflow decision recorded",
      `${task.taskReference} has immutable decision evidence.`,
    );
  }
  await workflowTable.refresh();
}

function editLookupValue(row: Record<string, unknown>) {
  Object.assign(lookupValueForm, row);
  openDrawer("lookup-value");
}

async function deleteLookupValue(row: Record<string, unknown>) {
  if (
    !(await confirmAction({
      title: "Delete " + entryLabel.value + "?",
      text: String(row.name),
      confirmButtonText: "Delete",
      destructive: true,
    }))
  ) {
    return;
  }
  await api.request(`/api/core/lookup-values/${row.id}`, { method: "DELETE" });
  await lookupValueTable.refresh();
  refreshReferenceArchive();
}

function resetLookupValueForm() {
  Object.assign(lookupValueForm, {
    id: "",
    code: "",
    name: "",
    sortOrder: 0,
    active: true,
  });
}

function resetExamBody() {
  Object.assign(examBodyForm, {
    id: "",
    code: "",
    name: "",
    countryId: "",
    active: true,
    version: 0,
  });
}
function openExamBody(row?: Record<string, unknown>) {
  resetExamBody();
  if (row) Object.assign(examBodyForm, row, { countryId: row.countryId ?? "" });
  openDrawer("exam-body");
}
async function saveExamBody() {
  const { id, code, name, countryId, active, version } = examBodyForm;
  const path = "/api/admissions/qualification-reference-data/exam-bodies";
  await api.request(id ? `${path}/${id}` : path, {
    method: id ? "PUT" : "POST",
    body: {
      code: code.trim(),
      name: name.trim(),
      countryId: countryId || null,
      active,
      expectedVersion: version,
    },
  });
  await examBodyTable.refresh();
  await showSuccess(id ? "Examination body updated" : "Examination body created", name);
}

async function saveQualificationSubject() {
  const subjectId = qualificationSubjectForm.id;
  const subjectLevel = qualificationSubjectForm.level as "O_LEVEL" | "A_LEVEL";
  await api.request(
    subjectId
      ? `/api/admissions/qualification-reference-data/subjects/${subjectId}`
      : "/api/admissions/qualification-reference-data/subjects",
    {
      method: subjectId ? "PUT" : "POST",
      body: {
        level: qualificationSubjectForm.level,
        code: qualificationSubjectForm.code.trim(),
        name: qualificationSubjectForm.name.trim(),
        subjectGroupCode: qualificationSubjectForm.subjectGroupCode,
        scienceSubject: qualificationSubjectForm.scienceSubject,
        mathematicsSubject: qualificationSubjectForm.mathematicsSubject,
        englishSubject: qualificationSubjectForm.englishSubject,
        active: qualificationSubjectForm.active,
        expectedVersion: qualificationSubjectForm.version,
      },
    },
  );
  resetQualificationSubjectForm(subjectLevel);
  await showSuccess(
    subjectId ? "Subject updated" : "Subject created",
    "Qualification subject reference data is updated.",
  );
  await loadCoreData();
  activeReferenceDataset.value =
    subjectLevel === "O_LEVEL" ? "o-level-subjects" : "a-level-subjects";
}

function editQualificationSubject(row: Record<string, unknown>, level: "O_LEVEL" | "A_LEVEL") {
  Object.assign(qualificationSubjectForm, {
    id: String(row.id),
    level,
    code: String(row.code),
    name: String(row.name),
    subjectGroupCode: String(row.subjectGroupCode),
    scienceSubject: Boolean(row.scienceSubject),
    mathematicsSubject: Boolean(row.mathematicsSubject),
    englishSubject: Boolean(row.englishSubject),
    active: Boolean(row.active),
    version: Number(row.version),
  });
  openDrawer("qualification-subject");
}

async function deleteQualificationSubject(row: Record<string, unknown>) {
  if (
    !(await confirmAction({
      title: "Delete qualification subject?",
      text: `${String(row.code)} · ${String(row.name)}`,
      confirmButtonText: "Delete subject",
      destructive: true,
    }))
  ) {
    return;
  }
  await api.request(
    `/api/admissions/qualification-reference-data/subjects/${row.id}?expectedVersion=${row.version}`,
    { method: "DELETE" },
  );
  await showSuccess(
    "Subject deleted",
    "The subject is no longer available for new qualification capture. Historical results are preserved.",
  );
  await loadCoreData();
}

function resetQualificationSubjectForm(level: "O_LEVEL" | "A_LEVEL" = "O_LEVEL") {
  Object.assign(qualificationSubjectForm, {
    id: "",
    level,
    code: "",
    name: "",
    subjectGroupCode: "HUMANITIES",
    scienceSubject: false,
    mathematicsSubject: false,
    englishSubject: false,
    active: true,
    version: 0,
  });
}

async function saveQualificationGrade() {
  const gradeId = qualificationGradeForm.id;
  const gradeLevel = qualificationGradeForm.level as "O_LEVEL" | "A_LEVEL";
  await api.request(
    gradeId
      ? `/api/admissions/qualification-reference-data/grades/${gradeId}`
      : "/api/admissions/qualification-reference-data/grades",
    {
      method: gradeId ? "PUT" : "POST",
      body: {
        level: qualificationGradeForm.level,
        grade: qualificationGradeForm.grade.trim(),
        points: qualificationGradeForm.points ?? null,
        pass: qualificationGradeForm.pass,
        sortOrder: qualificationGradeForm.sortOrder,
        expectedVersion: qualificationGradeForm.version,
      },
    },
  );
  resetQualificationGradeForm(gradeLevel);
  await showSuccess(
    gradeId ? "Grade updated" : "Grade created",
    "Qualification grade reference data is updated.",
  );
  await loadCoreData();
  activeReferenceDataset.value = gradeLevel === "O_LEVEL" ? "o-level-grades" : "a-level-grades";
}

function editQualificationGrade(row: Record<string, unknown>, level: "O_LEVEL" | "A_LEVEL") {
  Object.assign(qualificationGradeForm, {
    id: String(row.id),
    level,
    grade: String(row.grade),
    points: row.points === null || row.points === undefined ? undefined : Number(row.points),
    pass: Boolean(row.pass),
    sortOrder: Number(row.sortOrder),
    version: Number(row.version),
  });
  openDrawer("qualification-grade");
}

async function deleteQualificationGrade(
  row: Record<string, unknown>,
  level: "O_LEVEL" | "A_LEVEL",
) {
  if (
    !(await confirmAction({
      title: "Delete qualification grade?",
      text: `${level === "O_LEVEL" ? "O Level" : "A Level"} grade ${String(row.grade)}`,
      confirmButtonText: "Delete grade",
      destructive: true,
    }))
  ) {
    return;
  }
  await api.request(
    `/api/admissions/qualification-reference-data/grades/${row.id}?expectedVersion=${row.version}`,
    { method: "DELETE" },
  );
  await showSuccess(
    "Grade deleted",
    "The grade is no longer available for new qualification capture. Historical results are preserved.",
  );
  await loadCoreData();
  activeReferenceDataset.value = level === "O_LEVEL" ? "o-level-grades" : "a-level-grades";
}

function resetQualificationGradeForm(level: "O_LEVEL" | "A_LEVEL" = "O_LEVEL") {
  Object.assign(qualificationGradeForm, {
    id: "",
    level,
    grade: "",
    points: undefined,
    pass: false,
    sortOrder: 0,
    version: 0,
  });
}

function rowAction(
  payload: { action: { id: string }; row: Record<string, unknown> },
  handlers: Record<string, (row: Record<string, unknown>) => void | Promise<void>>,
) {
  return handlers[payload.action.id]?.(payload.row);
}

const { bind: bindCompactAction } = useCompactRegisterAction();
function compactRecords<Row extends { id: string }>(resource: string, rows: Ref<Row[]>) {
  const compact = ref<Row[]>([]) as Ref<Row[]>;
  let requested = "";
  return {
    records: () => [...rows.value, ...compact.value],
    resolve(id: string, params: RegisterParams = {}) {
      if (requested === id || rows.value.some((row) => row.id === id)) return;
      requested = id;
      void requestRegisterPage<Row>(api, resource, { id, size: 1, ...params })
        .then((page) => {
          if (requested === id) compact.value = page.items;
        })
        .catch((error) =>
          showError(
            resource === "users" ? "User unavailable" : "Record unavailable",
            api.errorMessage(error),
          ),
        );
    },
  };
}
let requestedUserPanel = "roles";
const compactUsers = compactRecords("users", users);
const compactCountries = compactRecords("countries", countries);
const compactValues = compactRecords("lookupValues", lookupValues);
bindCompactAction(
  "platform-users",
  compactUsers.records,
  { edit: (row) => editUser(row, requestedUserPanel), delete: disableUser },
  (scope, id) => {
    requestedUserPanel = scope === "audit" ? "audit" : "roles";
    activeTab.value = "users";
    compactUsers.resolve(id);
  },
);
bindCompactAction(
  "countries",
  compactCountries.records,
  { edit: editCountry, delete: deleteCountry },
  (_, id) => {
    activeTab.value = "reference";
    activeReferenceDataset.value = "countries";
    compactCountries.resolve(id);
  },
);
bindCompactAction(
  "lookup-values",
  compactValues.records,
  { edit: editLookupValue, delete: deleteLookupValue },
  (scope, id) => {
    if (typeof scope !== "string" || !scope) return;
    activeTab.value = "reference";
    activeReferenceDataset.value = scope;
    if (selectedCategory.value) compactValues.resolve(id, { lookupSetId: scope });
  },
);
</script>

<template>
  <UDashboardPanel>
    <template #header>
      <UDashboardNavbar title="Core Identity">
        <template #right>
          <UButton
            v-if="activeTab !== 'workflow' || workflowPanel === 'core'"
            icon="i-lucide-refresh-cw"
            label="Refresh"
            color="primary"
            :loading="loading"
            @click="loadCoreData"
          />
        </template>
      </UDashboardNavbar>
      <UDashboardToolbar>
        <template #left>
          <div class="flex flex-wrap gap-2">
            <UButton
              v-for="tab in tabs"
              :key="tab.id"
              :icon="tab.icon"
              :label="tab.label"
              :color="activeTab === tab.id ? 'primary' : 'neutral'"
              :variant="activeTab === tab.id ? 'solid' : 'ghost'"
              @click="activeTab = tab.id"
            />
          </div>
        </template>
      </UDashboardToolbar>
    </template>

    <template #body>
      <div class="min-w-0 space-y-3">
        <UAlert
          v-if="error"
          color="error"
          variant="soft"
          icon="i-lucide-circle-alert"
          title="Core error"
          :description="error"
        />

        <section v-if="activeTab === 'profile'" class="space-y-4">
          <EmhareRegisterPanel
            title="Institution profile"
            description="Single-institution identity, branding, contact and official document defaults."
          >
            <template #actions>
              <UButton
                icon="i-lucide-panel-right-open"
                label="Edit profile"
                color="primary"
                @click="openDrawer('profile')"
              />
            </template>
            <div class="grid gap-4 md:grid-cols-[8rem_minmax(0,1fr)] md:items-start">
              <div data-emhare-institution-logo aria-label="Institution logo" class="min-w-0">
                <div
                  class="flex aspect-square items-center justify-center overflow-hidden rounded-xl border border-muted bg-default p-3 shadow-sm"
                >
                  <USkeleton v-if="profileLogoLoading" class="size-full rounded-lg" />
                  <img
                    v-else-if="storedProfileLogoUrl"
                    :src="storedProfileLogoUrl"
                    :alt="`${institutionProfile.name} logo`"
                    class="size-full object-contain"
                  />
                  <div
                    v-else
                    data-emhare-logo-fallback
                    class="flex size-full flex-col items-center justify-center gap-2 rounded-lg bg-primary/10 text-primary"
                  >
                    <UIcon name="i-lucide-landmark" class="size-8" />
                    <span class="text-sm font-bold tracking-wide">
                      {{ institutionProfile.code || "Institution" }}
                    </span>
                  </div>
                </div>
                <p class="mt-2 text-center text-xs font-medium text-muted">Institution logo</p>
              </div>
              <EmhareDescriptionList :items="profileDetails" />
            </div>
          </EmhareRegisterPanel>

          <div class="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
            <EmhareKpiCard
              data-testid="core-stat-users"
              label="Users"
              :value="coreStatistics.userCount"
              icon="i-lucide-users"
            />
            <EmhareKpiCard
              data-testid="core-stat-roles"
              label="Published roles"
              :value="coreStatistics.roleCount"
              icon="i-lucide-shield-check"
            />
            <EmhareKpiCard
              data-testid="core-stat-permissions"
              label="Permissions"
              :value="coreStatistics.permissionCount"
              icon="i-lucide-list-checks"
            />
            <EmhareKpiCard
              data-testid="core-stat-lookup-sets"
              label="Reference categories"
              :value="coreStatistics.lookupSetCount"
              icon="i-lucide-bookmark"
            />
          </div>
        </section>

        <section v-if="activeTab === 'users'">
          <EmhareRegisterPanel title="Users" :record-count="userTable.total">
            <template #actions>
              <UButton
                v-if="canAssignRoles"
                icon="i-lucide-plus"
                label="Create user"
                color="primary"
                @click="createUser"
              />
            </template>
            <EmhareDataTable
              report="users"
              record-kind="platform-users"
              record-column="displayName"
              :columns="userColumns"
              :rows="users as unknown as Record<string, unknown>[]"
              :total="userTable.total"
              :state="userTableState"
              :loading="userTable.pending"
              :row-actions="[
                { id: 'edit', label: 'Edit profile', icon: 'i-lucide-pencil' },
                {
                  id: 'disable',
                  label: 'Disable',
                  icon: 'i-lucide-x-circle',
                  tone: 'error',
                },
              ]"
              @update:state="userTable.change"
              @row-action="rowAction($event, { edit: editUser, disable: disableUser })"
            >
              <template #status-cell="{ value }">
                <EmhareStatusPill
                  :label="String(value)"
                  :tone="
                    value === 'ACTIVE'
                      ? 'success'
                      : value === 'LOCKED'
                        ? 'warning'
                        : value === 'DISABLED'
                          ? 'error'
                          : 'neutral'
                  "
                />
              </template>
              <template #lastLoginAt-cell="{ value }">
                <span>{{ value ? new Date(String(value)).toLocaleString() : "Never" }}</span>
              </template>
            </EmhareDataTable>
          </EmhareRegisterPanel>
        </section>

        <section v-if="activeTab === 'reference'" class="space-y-4">
          <div class="flex flex-wrap items-end gap-3">
            <UFormField label="Reference data" class="w-full sm:w-80">
              <USelectMenu
                v-model="activeReferenceDataset"
                aria-label="Reference data"
                :items="referenceDatasets"
                value-key="value"
                :search-input="{ placeholder: 'Search reference data' }"
                class="w-full"
              />
            </UFormField>
            <EmhareRecordStatusSelect v-if="referenceArchive" v-model="referenceStatus" />
          </div>
          <EmhareRegisterPanel
            v-if="countryLookupSelected && referenceStatus !== 'deleted'"
            title="Countries"
            :record-count="countryTable.total"
          >
            <template #actions
              ><UButton icon="i-lucide-plus" label="Create country" @click="createCountry"
            /></template>
            <EmhareDataTable
              report="countries"
              record-kind="countries"
              record-column="name"
              :columns="countryColumns"
              :rows="countries as unknown as Record<string, unknown>[]"
              :total="countryTable.total"
              :state="countryTableState"
              :loading="countryTable.pending"
              :row-actions="[
                { id: 'edit', label: 'Edit', icon: 'i-lucide-pencil' },
                {
                  id: 'delete',
                  label: 'Delete',
                  icon: 'i-lucide-x-circle',
                  tone: 'error',
                },
              ]"
              @update:state="countryTable.change"
              @row-action="rowAction($event, { edit: editCountry, delete: deleteCountry })"
            />
          </EmhareRegisterPanel>
          <EmhareRegisterPanel
            v-if="selectedCategory && referenceStatus !== 'deleted'"
            :key="selectedCategory.id"
            :title="selectedCategory.name"
            :record-count="lookupValueTable.total"
          >
            <template #actions
              ><UButton
                icon="i-lucide-plus"
                :label="'Create ' + entryLabel"
                @click="createLookupValue"
            /></template>
            <EmhareDataTable
              report="lookupValues"
              :report-filters="{ lookupSetId: selectedLookupSetId }"
              record-kind="lookup-values"
              record-column="name"
              :columns="lookupValueColumns"
              :rows="lookupValues as unknown as Record<string, unknown>[]"
              :total="lookupValueTable.total"
              :state="lookupValueTableState"
              :loading="lookupValueTable.pending"
              :row-actions="[
                { id: 'edit', label: 'Edit', icon: 'i-lucide-pencil' },
                {
                  id: 'delete',
                  label: 'Delete',
                  icon: 'i-lucide-x-circle',
                  tone: 'error',
                },
              ]"
              @update:state="lookupValueTable.change"
              @row-action="
                rowAction($event, {
                  edit: editLookupValue,
                  delete: deleteLookupValue,
                })
              "
            >
              <template #active-cell="{ value }">
                <EmhareStatusPill
                  :label="value ? 'Active' : 'Inactive'"
                  :tone="value ? 'success' : 'neutral'"
                />
              </template>
            </EmhareDataTable>
          </EmhareRegisterPanel>

          <EmhareDeletedRegisterPanel
            v-if="referenceArchive && referenceStatus !== 'current'"
            :title="referenceArchive.title"
            :kind="referenceArchive.kind"
            :rows="deletedReferenceRecords"
            :table="archiveTable"
            :columns="referenceArchiveColumns"
            :loading="referenceArchiveLoading"
            :error="referenceArchiveError"
          />

          <EmhareRegisterPanel
            v-if="activeReferenceDataset === 'exam-bodies'"
            title="Examination bodies"
            :record-count="examBodyTable.total"
          >
            <template #actions>
              <UButton
                icon="i-lucide-plus"
                label="Create examination body"
                color="primary"
                @click="openExamBody()"
              />
            </template>
            <EmhareDataTable
              report="examBodies"
              :columns="examBodyColumns"
              :rows="examBodies"
              :total="examBodyTable.total"
              :state="examBodyTableState"
              :loading="examBodyTable.pending"
              :row-actions="[{ id: 'edit', label: 'Edit', icon: 'i-lucide-pencil' }]"
              @update:state="examBodyTable.change"
              @row-action="rowAction($event, { edit: openExamBody })"
            >
              <template #active-cell="{ value }">
                <EmhareStatusPill
                  :label="value ? 'Active' : 'Inactive'"
                  :tone="value ? 'success' : 'neutral'"
                />
              </template>
            </EmhareDataTable>
          </EmhareRegisterPanel>

          <EmhareRegisterPanel
            v-if="activeReferenceDataset === 'o-level-subjects'"
            title="O Level subjects"
            :record-count="oLevelSubjectTable.total"
          >
            <template #actions>
              <UButton
                icon="i-lucide-plus"
                label="Create O Level subject"
                color="primary"
                @click="createQualificationSubject('O_LEVEL')"
              />
            </template>
            <EmhareDataTable
              report="subjects"
              :report-filters="{ level: 'O_LEVEL' }"
              record-kind="qualification-subjects"
              record-column="name"
              :columns="qualificationSubjectColumns"
              :rows="oLevelSubjects"
              :total="oLevelSubjectTable.total"
              :state="oLevelSubjectTableState"
              :loading="oLevelSubjectTable.pending"
              :row-actions="[
                { id: 'edit', label: 'Edit', icon: 'i-lucide-pencil' },
                {
                  id: 'delete',
                  label: 'Delete',
                  icon: 'i-lucide-trash-2',
                  tone: 'error',
                },
              ]"
              @update:state="oLevelSubjectTable.change"
              @row-action="
                rowAction($event, {
                  edit: (row) => editQualificationSubject(row, 'O_LEVEL'),
                  delete: deleteQualificationSubject,
                })
              "
            >
              <template #scienceSubject-cell="{ value }">
                <EmhareStatusPill
                  :label="value ? 'Yes' : 'No'"
                  :tone="value ? 'success' : 'neutral'"
                />
              </template>
              <template #mathematicsSubject-cell="{ value }">
                <EmhareStatusPill
                  :label="value ? 'Yes' : 'No'"
                  :tone="value ? 'primary' : 'neutral'"
                />
              </template>
              <template #englishSubject-cell="{ value }">
                <EmhareStatusPill
                  :label="value ? 'Yes' : 'No'"
                  :tone="value ? 'warning' : 'neutral'"
                />
              </template>
              <template #active-cell="{ value }">
                <EmhareStatusPill
                  :label="value ? 'Active' : 'Inactive'"
                  :tone="value ? 'success' : 'neutral'"
                />
              </template>
            </EmhareDataTable>
          </EmhareRegisterPanel>

          <EmhareRegisterPanel
            v-if="activeReferenceDataset === 'a-level-subjects'"
            title="A Level subjects"
            :record-count="aLevelSubjectTable.total"
          >
            <template #actions>
              <UButton
                icon="i-lucide-plus"
                label="Create A Level subject"
                color="primary"
                @click="createQualificationSubject('A_LEVEL')"
              />
            </template>
            <EmhareDataTable
              report="subjects"
              :report-filters="{ level: 'A_LEVEL' }"
              record-kind="qualification-subjects"
              record-column="name"
              :columns="qualificationSubjectColumns"
              :rows="aLevelSubjects"
              :total="aLevelSubjectTable.total"
              :state="aLevelSubjectTableState"
              :loading="aLevelSubjectTable.pending"
              :row-actions="[
                { id: 'edit', label: 'Edit', icon: 'i-lucide-pencil' },
                {
                  id: 'delete',
                  label: 'Delete',
                  icon: 'i-lucide-trash-2',
                  tone: 'error',
                },
              ]"
              @update:state="aLevelSubjectTable.change"
              @row-action="
                rowAction($event, {
                  edit: (row) => editQualificationSubject(row, 'A_LEVEL'),
                  delete: deleteQualificationSubject,
                })
              "
            >
              <template #scienceSubject-cell="{ value }">
                <EmhareStatusPill
                  :label="value ? 'Yes' : 'No'"
                  :tone="value ? 'success' : 'neutral'"
                />
              </template>
              <template #mathematicsSubject-cell="{ value }">
                <EmhareStatusPill
                  :label="value ? 'Yes' : 'No'"
                  :tone="value ? 'primary' : 'neutral'"
                />
              </template>
              <template #englishSubject-cell="{ value }">
                <EmhareStatusPill
                  :label="value ? 'Yes' : 'No'"
                  :tone="value ? 'warning' : 'neutral'"
                />
              </template>
              <template #active-cell="{ value }">
                <EmhareStatusPill
                  :label="value ? 'Active' : 'Inactive'"
                  :tone="value ? 'success' : 'neutral'"
                />
              </template>
            </EmhareDataTable>
          </EmhareRegisterPanel>

          <EmhareRegisterPanel
            v-if="activeReferenceDataset === 'o-level-grades'"
            title="O Level grades"
            :record-count="oLevelGradeTable.total"
          >
            <template #actions>
              <UButton
                icon="i-lucide-plus"
                label="Create O Level grade"
                color="primary"
                @click="createQualificationGrade('O_LEVEL')"
              />
            </template>
            <EmhareDataTable
              report="grades"
              :report-filters="{ level: 'O_LEVEL' }"
              record-kind="qualification-grade-values"
              record-column="grade"
              :columns="qualificationGradeColumns"
              :rows="oLevelGrades"
              :total="oLevelGradeTable.total"
              :state="oLevelGradeTableState"
              :loading="oLevelGradeTable.pending"
              :row-actions="[
                { id: 'edit', label: 'Edit', icon: 'i-lucide-pencil' },
                {
                  id: 'delete',
                  label: 'Delete',
                  icon: 'i-lucide-trash-2',
                  tone: 'error',
                },
              ]"
              @update:state="oLevelGradeTable.change"
              @row-action="
                rowAction($event, {
                  edit: (row) => editQualificationGrade(row, 'O_LEVEL'),
                  delete: (row) => deleteQualificationGrade(row, 'O_LEVEL'),
                })
              "
            >
              <template #points-cell="{ value }">
                {{ value ?? "—" }}
              </template>
              <template #pass-cell="{ value }">
                <EmhareStatusPill
                  :label="value ? 'Pass' : 'Not a pass'"
                  :tone="value ? 'success' : 'neutral'"
                />
              </template>
            </EmhareDataTable>
          </EmhareRegisterPanel>

          <EmhareRegisterPanel
            v-if="activeReferenceDataset === 'a-level-grades'"
            title="A Level grades"
            :record-count="aLevelGradeTable.total"
          >
            <template #actions>
              <UButton
                icon="i-lucide-plus"
                label="Create A Level grade"
                color="primary"
                @click="createQualificationGrade('A_LEVEL')"
              />
            </template>
            <EmhareDataTable
              report="grades"
              :report-filters="{ level: 'A_LEVEL' }"
              record-kind="qualification-grade-values"
              record-column="grade"
              :columns="qualificationGradeColumns"
              :rows="aLevelGrades"
              :total="aLevelGradeTable.total"
              :state="aLevelGradeTableState"
              :loading="aLevelGradeTable.pending"
              :row-actions="[
                { id: 'edit', label: 'Edit', icon: 'i-lucide-pencil' },
                {
                  id: 'delete',
                  label: 'Delete',
                  icon: 'i-lucide-trash-2',
                  tone: 'error',
                },
              ]"
              @update:state="aLevelGradeTable.change"
              @row-action="
                rowAction($event, {
                  edit: (row) => editQualificationGrade(row, 'A_LEVEL'),
                  delete: (row) => deleteQualificationGrade(row, 'A_LEVEL'),
                })
              "
            >
              <template #points-cell="{ value }">
                {{ value ?? "—" }}
              </template>
              <template #pass-cell="{ value }">
                <EmhareStatusPill
                  :label="value ? 'Principal pass' : 'Not a principal pass'"
                  :tone="value ? 'success' : 'neutral'"
                />
              </template>
            </EmhareDataTable>
          </EmhareRegisterPanel>
        </section>

        <section v-if="activeTab === 'workflow'" class="space-y-4">
          <UTabs
            v-if="canReadCoreTasks && canReadAdmissionsTasks"
            v-model="workflowPanel"
            :items="workflowPanels"
            :content="false"
            variant="link"
            class="w-fit max-w-full"
          />
          <EmhareAdmissionsWorkflowTasks
            v-if="canReadAdmissionsTasks && workflowPanel === 'admissions'"
          />
          <template v-if="canReadCoreTasks && workflowPanel === 'core'">
            <dl class="emhare-register-counts">
              <div>
                <dt>Open</dt>
                <dd>{{ workflowTable.counts.OPEN ?? 0 }}</dd>
              </div>
              <div>
                <dt>Claimed</dt>
                <dd>{{ workflowTable.counts.CLAIMED ?? 0 }}</dd>
              </div>
              <div>
                <dt>Completed</dt>
                <dd>{{ workflowTable.counts.COMPLETED ?? 0 }}</dd>
              </div>
            </dl>
            <EmhareRegisterPanel title="Workflow tasks" :record-count="workflowTable.total">
              <EmhareDataTable
                :report="workflowTaskEndpoint"
                record-kind="workflow-tasks"
                record-column="taskReference"
                :columns="workflowColumns"
                :rows="workflowRows as unknown as Record<string, unknown>[]"
                :total="workflowTable.total"
                :state="workflowTableState"
                :loading="workflowTable.pending"
                :row-actions="[
                  {
                    id: 'open',
                    label: 'Open task',
                    icon: 'i-lucide-panel-right-open',
                  },
                ]"
                @update:state="workflowTable.change"
                @row-action="rowAction($event, { open: openWorkflowTask })"
              >
                <template #taskReference-cell="{ value, row }">
                  <div>
                    <p class="font-mono text-xs font-medium">{{ value }}</p>
                    <p class="text-xs text-muted">{{ row.workflowCode }}</p>
                  </div>
                </template>
                <template #dueAt-cell="{ value, row }">
                  <span
                    :class="
                      value &&
                      ['OPEN', 'CLAIMED'].includes(String(row.status)) &&
                      new Date(String(value)).getTime() < Date.now()
                        ? 'font-medium text-error'
                        : ''
                    "
                  >
                    {{ value ? new Date(String(value)).toLocaleString() : "No fixed due date" }}
                  </span>
                </template>
                <template #status-cell="{ value }">
                  <EmhareStatusPill
                    :label="String(value)"
                    :tone="
                      value === 'COMPLETED'
                        ? 'success'
                        : value === 'CLAIMED'
                          ? 'warning'
                          : value === 'CANCELLED'
                            ? 'error'
                            : 'primary'
                    "
                  />
                </template>
              </EmhareDataTable>
            </EmhareRegisterPanel>
          </template>
        </section>

        <section v-if="activeTab === 'audit'">
          <div class="space-y-4">
            <UTabs
              v-model="auditPanel"
              :items="auditPanels"
              :content="false"
              variant="link"
              class="w-fit max-w-full"
            />
            <dl class="emhare-register-counts">
              <div>
                <dt>Users</dt>
                <dd>{{ operationalReport.inventory.userCount }}</dd>
              </div>
              <div>
                <dt>Roles</dt>
                <dd>{{ operationalReport.inventory.roleCount }}</dd>
              </div>
              <div>
                <dt>Audit activity · 24h</dt>
                <dd>{{ operationalReport.auditEventsLast24Hours }}</dd>
              </div>
              <div>
                <dt>Login sessions · 24h</dt>
                <dd>{{ operationalReport.loginSessionsLast24Hours }}</dd>
              </div>
            </dl>

            <EmhareRegisterPanel
              v-if="auditPanel === 'activity'"
              title="Core activity"
              :record-count="auditTable.total"
            >
              <EmhareDataTable
                report="auditEvents"
                record-kind="audit-events"
                record-column="occurredAt"
                :columns="auditColumns"
                :rows="auditEvents as unknown as Record<string, unknown>[]"
                :total="auditTable.total"
                :state="auditTableState"
                :loading="auditTable.pending"
                @update:state="auditTable.change"
              >
                <template #occurredAt-cell="{ value }">
                  <span>{{ new Date(String(value)).toLocaleString() }}</span>
                </template>
                <template #eventType-cell="{ value }">
                  <span class="font-mono text-xs">{{ String(value) }}</span>
                </template>
                <template #actorUserId-cell="{ value }">
                  <span class="break-words">{{
                    value ? (auditActors[String(value)] ?? value) : "System"
                  }}</span>
                </template>
              </EmhareDataTable>
            </EmhareRegisterPanel>

            <EmhareRegisterPanel v-else title="Login sessions" :record-count="loginTable.total">
              <EmhareDataTable
                report="loginEvents"
                record-kind="login-events"
                record-column="occurredAt"
                :columns="loginColumns"
                :rows="loginEvents as unknown as Record<string, unknown>[]"
                :total="loginTable.total"
                :state="loginTableState"
                :loading="loginTable.pending"
                @update:state="loginTable.change"
              >
                <template #occurredAt-cell="{ value }">
                  <span>{{ new Date(String(value)).toLocaleString() }}</span>
                </template>
                <template #outcome-cell="{ value }">
                  <EmhareStatusPill
                    :label="String(value)"
                    :tone="value === 'SUCCESS' ? 'success' : 'error'"
                  />
                </template>
              </EmhareDataTable>
            </EmhareRegisterPanel>
          </div>
        </section>

        <EmhareRecordDrawer
          v-model:open="drawerOpen"
          :presentation="drawerKind === 'profile' || drawerKind === 'user' ? 'page' : 'sidepanel'"
          :title="drawerTitle"
          :description="drawerDescription"
          :submit-label="
            drawerKind === 'user'
              ? userForm.id
                ? 'Save changes'
                : userProvisioningSubmitLabel
              : drawerKind === 'workflow-task'
                ? selectedWorkflowTask?.status === 'OPEN'
                  ? 'Claim task'
                  : 'Record decision'
                : 'Save record'
          "
          :submit-icon="
            drawerKind === 'user' && !userForm.id
              ? userProvisioningStep === 'review'
                ? 'i-lucide-user-check'
                : 'i-lucide-arrow-right'
              : drawerKind === 'workflow-task'
                ? selectedWorkflowTask?.status === 'OPEN'
                  ? 'i-lucide-hand'
                  : 'i-lucide-gavel'
                : 'i-lucide-save'
          "
          :busy="drawerSaving"
          :submit-disabled="drawerSubmitDisabled"
          :submit-disabled-reason="
            pendingRoles?.invalid
              ? 'Complete the role and required academic units, or discard the incomplete row.'
              : undefined
          "
          :show-back="drawerKind === 'user' && !userForm.id && userProvisioningStep !== 'identity'"
          :width="drawerKind === 'profile' || drawerKind === 'user' ? 'xl' : 'lg'"
          @submit="submitDrawer"
          @back="returnToPreviousUserProvisioningStep"
          @close="handleDrawerClosed"
        >
          <div v-if="drawerKind === 'profile'" class="space-y-8 pb-2">
            <EmhareFormSection
              title="Institution identity"
              description="Names and codes used across operations and official records."
              icon="i-lucide-landmark"
            >
              <EmhareFormField
                v-model="profileForm.code"
                name="code"
                label="Institution code"
                required
              />
              <EmhareFormField
                v-model="profileForm.legacyCode"
                name="legacyCode"
                label="Legacy code"
                description="Retained for migration and reconciliation."
              />
              <EmhareFormField
                v-model="profileForm.name"
                name="name"
                label="Operating name"
                class="md:col-span-2"
                required
              />
              <EmhareFormField
                v-model="profileForm.legalName"
                name="legalName"
                label="Legal name"
                class="md:col-span-2"
                required
              />
              <EmhareFormField
                v-model="profileForm.registrarName"
                name="registrarName"
                label="Registrar name"
                description="Printed above the Registrar title on official admission letters."
                class="md:col-span-2"
                required
              />
            </EmhareFormSection>

            <USeparator />

            <EmhareFormSection
              title="Location and finance"
              description="Regional defaults used by operational services."
              icon="i-lucide-map-pinned"
            >
              <UFormField label="Country" required
                ><EmhareRemoteSelect
                  v-model="profileForm.countryCode"
                  aria-label="Country"
                  resource="countries"
                  :params="{ byCode: true }"
              /></UFormField>
              <EmhareFormField
                v-model="profileForm.timezone"
                type="searchable-select"
                name="timezone"
                label="Timezone"
                :items="timezoneOptions"
                required
              />
              <EmhareFormField
                v-model="profileForm.defaultCurrencyCode"
                type="select"
                name="defaultCurrencyCode"
                label="Transaction base currency"
                :items="baseCurrencyOptions"
                class="md:col-span-2"
                required
                disabled
                description="USD is the governed ledger base currency. ZWG transactions require an effective exchange rate."
              />
            </EmhareFormSection>

            <USeparator />

            <EmhareFormSection
              title="Bank details"
              description="Maintain every institution-owned payment account printed on official documents. At least one USD/Nostro and one ZWG account are required."
              icon="i-lucide-landmark"
            >
              <div class="space-y-3 md:col-span-2">
                <UAlert
                  color="primary"
                  variant="soft"
                  icon="i-lucide-badge-dollar-sign"
                  title="Currency-specific payment accounts"
                  description="USD accounts are labelled as Nostro accounts on offer letters. ZWG transactions still require the effective Finance exchange rate when applicable."
                />
                <div
                  v-for="(bankAccount, index) in profileBankAccounts"
                  :key="`${bankAccount.currencyCode}-${index}`"
                  class="rounded-lg border border-muted bg-elevated/40 p-4"
                >
                  <div class="mb-4 flex items-center justify-between gap-3">
                    <div class="flex items-center gap-2">
                      <UBadge color="primary" variant="soft">
                        {{ bankAccount.currencyCode }} account
                      </UBadge>
                      <span class="text-sm font-medium text-default">
                        {{ bankAccount.bankName || `Payment account ${index + 1}` }}
                      </span>
                    </div>
                    <UButton
                      label="Remove"
                      icon="i-lucide-trash-2"
                      color="error"
                      variant="ghost"
                      size="sm"
                      @click="removeProfileBankAccount(index)"
                    />
                  </div>
                  <div class="grid gap-4 md:grid-cols-2">
                    <EmhareFormField
                      v-model="bankAccount.currencyCode"
                      type="select"
                      :name="`bankAccounts.${index}.currencyCode`"
                      label="Account currency"
                      :items="paymentCurrencyOptions"
                      required
                    />
                    <EmhareFormField
                      v-model="bankAccount.bankName"
                      :name="`bankAccounts.${index}.bankName`"
                      label="Bank name"
                      placeholder="CBZ BANK"
                      required
                    />
                    <EmhareFormField
                      v-model="bankAccount.accountNumber"
                      :name="`bankAccounts.${index}.accountNumber`"
                      label="Account number"
                      required
                    />
                    <EmhareFormField
                      v-model="bankAccount.accountName"
                      :name="`bankAccounts.${index}.accountName`"
                      label="Account name"
                    />
                    <EmhareFormField
                      v-model="bankAccount.branchName"
                      :name="`bankAccounts.${index}.branchName`"
                      label="Branch"
                      placeholder="Kwame Nkrumah Avenue, Harare"
                    />
                    <EmhareFormField
                      v-model="bankAccount.branchSortCode"
                      :name="`bankAccounts.${index}.branchSortCode`"
                      label="Branch sort code"
                    />
                    <EmhareFormField
                      v-model="bankAccount.swiftCode"
                      :name="`bankAccounts.${index}.swiftCode`"
                      label="SWIFT code"
                    />
                    <EmhareFormField
                      v-model="bankAccount.paymentReferenceInstructions"
                      :name="`bankAccounts.${index}.paymentReferenceInstructions`"
                      label="Payment reference instructions"
                      description="Applicants receive a registration number when they accept the offer and must quote it when paying."
                    />
                  </div>
                </div>
                <UButton
                  label="Add bank account"
                  icon="i-lucide-plus"
                  color="primary"
                  variant="outline"
                  @click="addProfileBankAccount"
                />
              </div>
            </EmhareFormSection>

            <USeparator />

            <EmhareFormSection
              title="Public contact details"
              description="Contact information shown on institution-issued communication."
              icon="i-lucide-contact"
            >
              <EmhareFormField
                v-model="profileContactForm.email"
                type="email"
                name="contactEmail"
                label="Email address"
                placeholder="info@example.ac.zw"
              />
              <EmhareFormField
                v-model="profileContactForm.phone"
                type="phone"
                name="contactPhone"
                label="Phone number"
                placeholder="+263 ..."
              />
              <EmhareFormField
                v-model="profileContactForm.website"
                name="contactWebsite"
                label="Website"
                placeholder="https://www.example.ac.zw"
                class="md:col-span-2"
              />
            </EmhareFormSection>

            <USeparator />

            <EmhareFormSection
              title="Brand and official documents"
              description="Visual identity used by eMhare and generated records."
              icon="i-lucide-palette"
            >
              <div
                class="grid gap-5 rounded-xl border border-muted bg-elevated/40 p-4 md:col-span-2 sm:grid-cols-[8rem_minmax(0,1fr)]"
              >
                <div
                  class="flex aspect-square items-center justify-center overflow-hidden rounded-xl border border-muted bg-default p-3 shadow-sm"
                >
                  <img
                    v-if="activeProfileLogoUrl"
                    :src="activeProfileLogoUrl"
                    :alt="`${profileForm.name} logo preview`"
                    class="size-full object-contain"
                  />
                  <UIcon v-else name="i-lucide-image-plus" class="size-10 text-dimmed" />
                </div>
                <div class="min-w-0 space-y-3">
                  <div>
                    <p class="text-sm font-semibold text-highlighted">Institution logo</p>
                    <p class="mt-1 text-sm text-muted">
                      Use a transparent PNG or a JPEG under 2 MB. A square or horizontal mark with
                      clear padding works best.
                    </p>
                  </div>
                  <EmhareFormField
                    :model-value="profileLogoFile"
                    type="file"
                    name="institutionLogo"
                    label="Choose logo"
                    accept="image/png,image/jpeg"
                    @update:model-value="selectProfileLogo"
                  />
                  <div
                    v-if="storedProfileLogo || profileLogoFile"
                    class="flex flex-wrap items-center gap-2 text-xs text-muted"
                  >
                    <span class="truncate">
                      {{ profileLogoFile?.name || storedProfileLogo?.originalFileName }}
                    </span>
                    <span v-if="profileLogoLoading">Loading preview…</span>
                    <UButton
                      label="Remove"
                      icon="i-lucide-trash-2"
                      color="error"
                      variant="ghost"
                      size="xs"
                      @click="removeProfileLogo"
                    />
                  </div>
                </div>
              </div>
              <div
                class="grid gap-5 rounded-xl border border-muted bg-elevated/40 p-4 md:col-span-2 sm:grid-cols-[8rem_minmax(0,1fr)]"
              >
                <div
                  class="flex aspect-square items-center justify-center overflow-hidden rounded-xl border border-muted bg-default p-3 shadow-sm"
                >
                  <img
                    v-if="activeProfileRegistrarSignatureUrl"
                    :src="activeProfileRegistrarSignatureUrl"
                    :alt="`${profileForm.registrarName} signature preview`"
                    class="size-full object-contain"
                  />
                  <UIcon v-else name="i-lucide-signature" class="size-10 text-dimmed" />
                </div>
                <div class="min-w-0 space-y-3">
                  <div>
                    <p class="text-sm font-semibold text-highlighted">Registrar signature</p>
                    <p class="mt-1 text-sm text-muted">
                      Upload the transparent PNG or JPEG signature printed above the configured
                      Registrar name on new offer letters.
                    </p>
                  </div>
                  <EmhareFormField
                    :model-value="profileRegistrarSignatureFile"
                    type="file"
                    name="registrarSignature"
                    label="Choose registrar signature"
                    accept="image/png,image/jpeg"
                    @update:model-value="selectProfileRegistrarSignature"
                  />
                  <div
                    v-if="storedProfileRegistrarSignature || profileRegistrarSignatureFile"
                    class="flex flex-wrap items-center gap-2 text-xs text-muted"
                  >
                    <span class="truncate">
                      {{
                        profileRegistrarSignatureFile?.name ||
                        storedProfileRegistrarSignature?.originalFileName
                      }}
                    </span>
                    <span v-if="profileRegistrarSignatureLoading"> Loading preview… </span>
                    <UButton
                      label="Remove"
                      icon="i-lucide-trash-2"
                      color="error"
                      variant="ghost"
                      size="xs"
                      @click="removeProfileRegistrarSignature"
                    />
                  </div>
                </div>
              </div>
              <EmhareFormField
                v-model="profileBrandingForm.documentHeader"
                name="documentHeader"
                label="Official document header"
                class="md:col-span-2"
                placeholder="University of Zimbabwe"
              />
              <EmhareFormField
                v-model="profileBrandingForm.primaryColor"
                type="color"
                name="primaryColor"
                label="Primary colour"
              />
              <EmhareFormField
                v-model="profileBrandingForm.secondaryColor"
                type="color"
                name="secondaryColor"
                label="Accent colour"
              />
            </EmhareFormSection>
          </div>

          <div v-else-if="drawerKind === 'user'" class="space-y-6 pb-2">
            <template v-if="!userForm.id">
              <EmhareJourneyStepper
                :steps="userProvisioningSteps"
                :current-step="userProvisioningStep"
                label="User profile completion"
                @update:current-step="userProvisioningStep = $event"
              />

              <div v-if="userProvisioningStep === 'identity'" class="space-y-5">
                <UAlert
                  color="primary"
                  variant="soft"
                  icon="i-lucide-key-round"
                  title="Keycloak account included"
                  description="Create or link a sign-in account. New users receive a temporary password. Roles take effect after approval."
                />
                <EmhareFormSection
                  title="User identity"
                  description="The email is the username the person signs in with. Existing Keycloak users are linked by email; otherwise a new identity is created."
                  icon="i-lucide-user-round"
                >
                  <EmhareFormField
                    v-model="userForm.email"
                    type="email"
                    name="email"
                    label="Email"
                    required
                  />
                  <EmhareFormField
                    v-model="userForm.displayName"
                    name="displayName"
                    label="Display name"
                    required
                  />
                  <EmhareFormField
                    v-model="userForm.phoneNumber"
                    type="phone"
                    name="phoneNumber"
                    label="Phone number"
                  />
                </EmhareFormSection>
              </div>

              <div v-else-if="userProvisioningStep === 'access'" class="space-y-4">
                <p class="text-sm text-muted">
                  Choose a published role. Each role follows its latest approved version.
                </p>
                <div
                  v-for="(assignment, index) in userAccessDrafts"
                  :key="assignment.key"
                  class="space-y-3 border-b border-default pb-4"
                >
                  <div class="flex items-center gap-3">
                    <UFormField
                      class="min-w-0 flex-1"
                      :label="index ? 'Role ' + (index + 1) : 'Role'"
                      required
                    >
                      <EmhareRemoteSelect
                        class="w-full"
                        :model-value="assignment.roleId"
                        aria-label="Role"
                        resource="governedRoles"
                        :format-label="publishedRoleLabel"
                        placeholder="Search published roles"
                        @selected="updateUserProvisioningRole(assignment, $event)"
                      />
                    </UFormField>
                    <UButton
                      v-if="userAccessDrafts.length > 1"
                      class="self-end"
                      icon="i-lucide-trash-2"
                      color="neutral"
                      variant="ghost"
                      :aria-label="'Remove role ' + (index + 1)"
                      @click="removeUserAccessDraft(assignment.key)"
                    />
                  </div>
                  <p v-if="assignment.loading" class="text-sm text-muted">Loading permissions…</p>
                  <template v-else-if="assignment.version">
                    <div v-for="slot in assignment.version.scopeSlots" :key="slot.slotKey">
                      <UFormField
                        v-if="slot.scopeType === 'ACADEMIC_UNIT'"
                        :label="slot.description || slot.slotKey"
                        :required="slot.required"
                      >
                        <EmhareRemoteSelect
                          :model-value="assignment.bindings[slot.slotKey]"
                          resource="academicUnits"
                          :params="{ status: 'ACTIVE' }"
                          class="w-full"
                          placeholder="Choose an academic unit"
                          @selected="selectProvisioningUnit(assignment, slot.slotKey, $event)"
                        />
                      </UFormField>
                      <UBadge
                        v-else
                        color="neutral"
                        variant="subtle"
                        :label="slot.scopeType === 'SELF' ? 'Own records' : 'Institution-wide'"
                      />
                    </div>
                    <details v-if="assignment.version.grants.length" class="text-sm">
                      <summary class="cursor-pointer font-medium text-primary">
                        View permissions ({{ assignment.version.grants.length }})
                      </summary>
                      <ul class="mt-2 max-h-48 overflow-auto text-muted">
                        <li
                          v-for="grant in assignment.version.grants"
                          :key="grant.capabilityCode + grant.scopeSlotKey"
                        >
                          {{ grant.capabilityName || grant.capabilityCode }} ·
                          {{ grant.scopeSlotKey }}
                        </li>
                      </ul>
                    </details>
                    <p v-else class="text-sm text-warning">
                      This role has no permissions. Choose another role.
                    </p>
                    <p
                      v-if="repeatedAssignment(assignment)"
                      role="alert"
                      class="text-sm text-error"
                    >
                      This role and scope are already selected.
                    </p>
                  </template>
                </div>

                <UButton
                  icon="i-lucide-plus"
                  label="Add another role"
                  color="primary"
                  variant="outline"
                  @click="addUserAccessDraft"
                />
              </div>

              <div v-else class="space-y-5">
                <UAlert
                  color="primary"
                  variant="soft"
                  icon="i-lucide-user-check"
                  title="Review account and roles"
                  description="Access starts when the role assignments are approved. Check each scope before creating the account."
                />

                <div class="rounded-xl border border-muted bg-elevated/40 p-5">
                  <p class="text-xs font-semibold uppercase tracking-wide text-muted">Identity</p>
                  <p class="mt-2 text-base font-semibold text-highlighted">
                    {{ userForm.displayName }}
                  </p>
                  <p class="mt-1 text-sm text-muted">
                    {{ userForm.email }}
                  </p>
                  <p v-if="userForm.phoneNumber" class="mt-1 text-sm text-muted">
                    {{ displayPhone(userForm.phoneNumber) }}
                  </p>
                </div>

                <div class="space-y-3">
                  <p class="text-xs font-semibold uppercase tracking-wide text-muted">
                    Requested roles
                  </p>
                  <div
                    v-for="assignment in userAccessDrafts"
                    :key="assignment.key"
                    class="rounded-xl border border-muted px-4 py-4"
                  >
                    <div class="flex flex-wrap items-start justify-between gap-2">
                      <div>
                        <p class="text-sm font-semibold text-highlighted">
                          {{ assignment.name }}
                        </p>
                        <p
                          v-for="slot in assignment.version?.scopeSlots"
                          :key="slot.slotKey"
                          class="mt-1 text-xs text-muted"
                        >
                          {{ slot.description || slot.slotKey }} ·
                          {{
                            slot.scopeType === "SELF"
                              ? "Own records"
                              : slot.scopeType === "INSTITUTION"
                                ? "Institution-wide"
                                : assignment.units[slot.slotKey] || "Optional"
                          }}
                        </p>
                      </div>
                      <UBadge
                        :label="
                          assignment.version?.grants.length === 1
                            ? '1 permission'
                            : assignment.version?.grants.length + ' permissions'
                        "
                        color="primary"
                        variant="soft"
                      />
                    </div>
                  </div>
                </div>
              </div>
            </template>

            <div v-else :inert="drawerSaving" class="space-y-5">
              <EmhareFormSection
                title="User identity"
                description="Keycloak manages sign-in credentials."
                icon="i-lucide-user-round"
              >
                <EmhareFormField
                  v-model="userForm.email"
                  type="email"
                  name="email"
                  label="Email"
                  required
                  readonly
                />
                <EmhareFormField
                  v-model="userForm.displayName"
                  name="displayName"
                  label="Display name"
                  required
                />
                <EmhareFormField
                  v-model="userForm.phoneNumber"
                  type="phone"
                  name="phoneNumber"
                  label="Phone number"
                />
                <EmhareFormField
                  v-model="userForm.status"
                  type="select"
                  name="status"
                  label="Account status"
                  :items="userStatuses"
                  required
                />
              </EmhareFormSection>

              <UTabs
                v-if="canInspectAccess"
                v-model="userPanel"
                :items="userPanels"
                :content="false"
                class="w-fit max-w-full"
                variant="link"
              />
              <EmhareUserEffectiveAccess
                v-if="canInspectAccess"
                :key="userForm.id"
                :user-id="userForm.id"
                :panel="userPanel"
              >
                <template #assignments="{ showEmpty }">
                  <EmhareUserAssignments
                    v-if="canAssignRoles"
                    :user-id="userForm.id"
                    :show-empty="showEmpty"
                    @change="pendingRoles = $event"
                  />
                </template>
              </EmhareUserEffectiveAccess>
              <template v-if="userPanel === 'audit'">
                <UTabs
                  v-if="canReadSessions"
                  v-model="userAuditPanel"
                  :items="userAuditPanels"
                  :content="false"
                  size="sm"
                  class="w-fit max-w-full"
                />
                <EmhareRegisterPanel
                  v-if="canReadSessions && userAuditPanel === 'sessions'"
                  title="Login sessions"
                  :record-count="userLoginTable.total"
                >
                  <template #actions>
                    <UButton
                      icon="i-lucide-refresh-cw"
                      label="Refresh sessions"
                      variant="outline"
                      :loading="userLoginTable.pending"
                      @click="userLoginTable.refresh"
                    />
                  </template>
                  <EmhareDataTable
                    report="userLoginEvents"
                    :report-filters="{ userId: userForm.id }"
                    :columns="userLoginColumns"
                    :rows="userLogins as unknown as Record<string, unknown>[]"
                    :total="userLoginTable.total"
                    :state="userLoginTableState"
                    :loading="userLoginTable.pending"
                    :export-options="[]"
                    @update:state="userLoginTable.change"
                  >
                    <template #occurredAt-cell="{ value }">{{
                      new Date(String(value)).toLocaleString()
                    }}</template>
                    <template #outcome-cell="{ value }">
                      <EmhareStatusPill
                        :label="String(value)"
                        :tone="value === 'SUCCESS' ? 'success' : 'error'"
                      />
                    </template>
                    <template #ipAddress-cell="{ value }">{{ value || "Unknown" }}</template>
                    <template #userAgent-cell="{ value }">
                      <span :title="String(value ?? '')">{{
                        describeLoginAgent(String(value ?? ""))
                      }}</span>
                    </template>
                  </EmhareDataTable>
                </EmhareRegisterPanel>
                <EmhareRecordAuditHistory
                  v-else-if="userAudit"
                  v-bind="userAudit"
                  :load-page="loadUserAuditPage"
                />
                <div v-else-if="auditFailed" role="alert" class="emhare-panel p-4 text-sm">
                  Audit history could not be loaded.
                  <UButton label="Retry audit history" variant="link" @click="auditRetry++" />
                </div>
                <p v-else class="emhare-panel p-4 text-sm text-muted" role="status">
                  {{
                    userAudit === null ? "No audit history available." : "Loading audit history…"
                  }}
                </p>
              </template>
            </div>
          </div>

          <div v-else-if="drawerKind === 'country'" class="grid gap-4 sm:grid-cols-2">
            <EmhareFormField v-model="countryForm.iso2Code" name="iso2Code" label="ISO2" required />
            <EmhareFormField v-model="countryForm.iso3Code" name="iso3Code" label="ISO3" required />
            <EmhareFormField v-model="countryForm.name" name="countryName" label="Name" required />
            <EmhareFormField
              v-model="countryForm.nationalityName"
              name="nationalityName"
              label="Nationality"
              required
            />
          </div>

          <div v-else-if="drawerKind === 'lookup-value'" class="space-y-4">
            <EmhareFormField
              v-model="lookupValueForm.code"
              name="lookupValueCode"
              :readonly="Boolean(lookupValueForm.id)"
              label="Code"
              required
            />
            <EmhareFormField
              v-model="lookupValueForm.name"
              name="lookupValueName"
              label="Name"
              required
            />
            <EmhareFormField
              v-model="lookupValueForm.sortOrder"
              type="number"
              name="sortOrder"
              label="Sort order"
            />
            <EmhareFormField
              v-model="lookupValueForm.active"
              type="toggle"
              name="active"
              label="Active"
            />
          </div>

          <div v-else-if="drawerKind === 'exam-body'" class="space-y-4">
            <EmhareFormField
              v-model="examBodyForm.code"
              label="Code"
              name="examBodyCode"
              required
            />
            <EmhareFormField
              v-model="examBodyForm.name"
              label="Name"
              name="examBodyName"
              required
            />
            <EmhareFormField
              v-model="examBodyForm.countryId"
              label="Country"
              name="examBodyCountry"
              type="searchable-select"
              resource="countries"
            />
            <EmhareFormField
              v-model="examBodyForm.active"
              label="Active"
              name="active"
              type="toggle"
            />
          </div>

          <div v-else-if="drawerKind === 'qualification-subject'" class="space-y-4">
            <UAlert
              color="primary"
              variant="soft"
              icon="i-lucide-book-open-check"
              :title="
                qualificationSubjectForm.level === 'A_LEVEL' ? 'A Level subject' : 'O Level subject'
              "
              description="Changes apply to new applicant qualification capture. Existing result snapshots remain unchanged."
            />
            <div class="grid gap-4 sm:grid-cols-2">
              <EmhareFormField
                v-model="qualificationSubjectForm.code"
                name="qualificationSubjectCode"
                label="Subject code"
                required
              />
              <EmhareFormField
                v-model="qualificationSubjectForm.subjectGroupCode"
                type="select"
                name="qualificationSubjectGroup"
                label="Subject group"
                :items="qualificationSubjectGroups"
                required
              />
            </div>
            <EmhareFormField
              v-model="qualificationSubjectForm.name"
              name="qualificationSubjectName"
              label="Subject name"
              required
            />
            <div class="grid gap-3 sm:grid-cols-3">
              <EmhareFormField
                v-model="qualificationSubjectForm.scienceSubject"
                type="toggle"
                name="qualificationScienceSubject"
                label="Science"
                description="Can independently satisfy a Science pass requirement."
              />
              <EmhareFormField
                v-model="qualificationSubjectForm.mathematicsSubject"
                type="toggle"
                name="qualificationMathematicsSubject"
                label="Mathematics"
                description="Can independently satisfy a Mathematics pass requirement."
              />
              <EmhareFormField
                v-model="qualificationSubjectForm.englishSubject"
                type="toggle"
                name="qualificationEnglishSubject"
                label="English"
                description="Can independently satisfy an English pass requirement."
              />
            </div>
            <EmhareFormField
              v-model="qualificationSubjectForm.active"
              type="toggle"
              name="qualificationSubjectActive"
              label="Available for capture"
              description="Inactive subjects remain in the register but cannot be selected for new applicant results."
            />
          </div>

          <div v-else-if="drawerKind === 'qualification-grade'" class="space-y-4">
            <UAlert
              color="primary"
              variant="soft"
              icon="i-lucide-graduation-cap"
              :title="
                qualificationGradeForm.level === 'A_LEVEL' ? 'A Level grade' : 'O Level grade'
              "
              description="Grade outcomes feed qualification validation. A Level points also feed applicant points calculation."
            />
            <div class="grid gap-4 sm:grid-cols-2">
              <EmhareFormField
                v-model="qualificationGradeForm.grade"
                name="qualificationGrade"
                label="Grade"
                required
              />
              <EmhareFormField
                v-model="qualificationGradeForm.sortOrder"
                type="number"
                name="qualificationGradeSortOrder"
                label="Display order"
                required
              />
            </div>
            <EmhareFormField
              v-model="qualificationGradeForm.points"
              type="number"
              name="qualificationGradePoints"
              label="Points"
              description="Leave blank when the grade carries no points."
            />
            <EmhareFormField
              v-model="qualificationGradeForm.pass"
              type="toggle"
              name="qualificationGradePass"
              :label="qualificationGradeForm.level === 'A_LEVEL' ? 'Principal pass' : 'Pass'"
            />
          </div>

          <div v-else-if="drawerKind === 'workflow-task' && selectedWorkflowTask" class="space-y-4">
            <EmhareCompactRecordLink
              kind="workflow-instances"
              :record-id="selectedWorkflowTask.workflowInstanceId"
              >View workflow instance</EmhareCompactRecordLink
            >
            <UAlert
              :color="
                selectedWorkflowTask.status === 'COMPLETED'
                  ? 'success'
                  : selectedWorkflowTask.status === 'CLAIMED'
                    ? 'warning'
                    : 'primary'
              "
              variant="soft"
              :icon="
                selectedWorkflowTask.status === 'COMPLETED'
                  ? 'i-lucide-circle-check'
                  : 'i-lucide-list-todo'
              "
              :title="selectedWorkflowTask.title"
              :description="selectedWorkflowTask.description"
            />
            <EmhareDescriptionList
              :items="[
                {
                  label: 'Subject',
                  value: `${selectedWorkflowTask.subjectReference} · ${selectedWorkflowTask.subjectType}`,
                },
                {
                  label: 'Assigned to',
                  value:
                    selectedWorkflowTask.assigneeType === 'USER'
                      ? selectedWorkflowTask.assignedUserName
                      : selectedWorkflowTask.assignedRoleName,
                },
                {
                  label: 'Scope',
                  value:
                    selectedWorkflowTask.scopeType === 'INSTITUTION'
                      ? 'Institution-wide'
                      : (academicSetup.overview.value?.academicUnits.find(
                          (unit) => unit.id === selectedWorkflowTask?.academicUnitId,
                        )?.name ?? 'Academic unit'),
                },
                {
                  label: 'Due',
                  value: selectedWorkflowTask.dueAt
                    ? new Date(selectedWorkflowTask.dueAt).toLocaleString()
                    : 'No fixed due date',
                },
                { label: 'Status', value: selectedWorkflowTask.status },
                {
                  label: 'Claimed by',
                  value: selectedWorkflowTask.claimedByUserName ?? 'Not claimed',
                },
              ]"
            />
            <template v-if="selectedWorkflowTask.status === 'CLAIMED'">
              <EmhareFormField
                v-model="workflowDecisionForm.decisionCode"
                type="select"
                name="workflowDecision"
                label="Decision"
                :items="[
                  { label: 'Approved', value: 'APPROVED' },
                  { label: 'Rejected', value: 'REJECTED' },
                  { label: 'Returned for correction', value: 'RETURNED' },
                  { label: 'Completed', value: 'COMPLETED' },
                ]"
                required
              />
              <EmhareFormField
                v-model="workflowDecisionForm.comment"
                type="textarea"
                name="workflowComment"
                label="Decision evidence"
                description="Record the factual basis, checks performed, and any follow-up required. This becomes immutable workflow evidence."
                required
              />
            </template>
            <EmharePaginatedCollection
              v-if="selectedWorkflowTask.decisions.length"
              :items="selectedWorkflowTask.decisions"
              v-slot="{ items: paginatedWorkflowDecisions }"
            >
              <div class="space-y-2">
                <h3 class="text-sm font-semibold">Decision history</h3>
                <div
                  v-for="decision in paginatedWorkflowDecisions"
                  :key="decision.id"
                  class="rounded-md border border-muted p-3"
                >
                  <div class="flex items-center justify-between gap-2">
                    <EmhareStatusPill :label="decision.decisionCode" tone="success" />
                    <span class="text-xs text-muted">{{
                      new Date(decision.decidedAt).toLocaleString()
                    }}</span>
                  </div>
                  <p class="mt-2 text-sm">
                    <EmhareCompactRecordLink kind="workflow-decisions" :record-id="decision.id">{{
                      decision.comment || decision.decisionCode
                    }}</EmhareCompactRecordLink>
                  </p>
                  <p class="mt-1 text-xs text-muted">{{ decision.actorName }}</p>
                </div>
              </div>
            </EmharePaginatedCollection>
          </div>
        </EmhareRecordDrawer>
      </div>
    </template>
  </UDashboardPanel>
</template>
