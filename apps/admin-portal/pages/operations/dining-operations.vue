<script setup lang="ts">
import {
  useCampusRegister,
  firstCampusOption,
} from "@emhare/portal-shell/composables/useCampusRegister";

import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import type { TableColumn } from "@nuxt/ui";
import Swal from "sweetalert2";
import { requestRegisterPage } from "@emhare/portal-shell/utils/register-page";
import type { ServiceRegistrationOption } from "@emhare/portal-shell/types/student-records";

import type {
  DiningOperationsRegister,
  DiningAttendanceStatisticSummary,
  DiningSetupRegister,
  DiningWorkflowEventSummary,
  MealAttendanceSummary,
  MealServiceSessionSummary,
  StudentDietaryRequirementSummary,
  StudentDiningAssignmentSummary,
} from "@emhare/portal-shell/types/dining";

definePageMeta({ layout: "dashboard" });

type DrawerMode = "assignment" | "dietary" | "session" | "attendance" | "reconcile";

const api = useEmhareApi();
const toast = useToast();
const { showError } = useEmhareConfirm();
const academicPeriodContext = useAcademicPeriodContext();
const loading = ref(false);
const saving = ref(false);
const actionRecordId = ref<string | null>(null);
const loadError = ref("");
const dependencyWarnings = ref<string[]>([]);
const activeDataset = ref("assignments");
const drawerOpen = ref(false);
const drawerMode = ref<DrawerMode>("assignment");
const selectedSession = ref<MealServiceSessionSummary | null>(null);
const lastAttendanceResult = ref<MealAttendanceSummary | null>(null);

const register = ref<DiningOperationsRegister>({
  assignments: [],
  dietaryRequirements: [],
  sessions: [],
  attendanceEvents: [],
  reversals: [],
  workflowEvents: [],
  attendanceStatistics: [],
});
const campusScope = computed(() => ({
  academicPeriodId: academicPeriodContext.selectedAcademicPeriodId.value,
  academicPeriodCode: academicPeriodContext.selectedAcademicPeriodCode.value,
  startDate: academicPeriodContext.selectedAcademicPeriod.value?.startDate,
  endDate: academicPeriodContext.selectedAcademicPeriod.value?.endDate,
}));
const campus = useCampusRegister(
  api,
  "/api/dining/operations",
  register,
  activeDataset,
  {
    assignments: "assignments",
    dietary: "dietaryRequirements",
    sessions: "sessions",
    attendance: "attendanceEvents",
    statistics: "attendanceStatistics",
    history: "workflowEvents",
  },
  () => campusScope.value,
  {
    "student-dining-assignments": "assignments",
    "dietary-requirements": "dietaryRequirements",
    "meal-service-sessions": "sessions",
    "meal-attendance-events": "attendanceEvents",
    "dining-workflow-events": "workflowEvents",
  },
);
const defaults = ref<Record<string, any[]>>({});
async function options(
  resource: string,
  params: Record<string, any> = {},
  path = "/api/dining/setup",
) {
  return firstCampusOption<any>(api, path + "/lookups/" + resource, params);
}

const setup = ref<DiningSetupRegister>({
  diningHalls: [],
  mealOptions: [],
  serviceTimes: [],
  diningPlans: [],
  planMeals: [],
  hallAssignmentRules: [],
  attendantAssignments: [],
});
const registrations = ref<ServiceRegistrationOption[]>([]);
const registrationScope = computed(() => ({
  academicPeriodId: academicPeriodContext.selectedAcademicPeriodId.value,
}));

const assignmentForm = reactive({
  studentId: "",
  studentNumber: "",
  studentName: "",
  academicPeriodId: "",
  academicPeriodCode: "",
  programmeCode: "",
  studentGroupCode: "",
  diningHallId: "",
  diningPlanId: "",
  accommodationAllocationId: "",
  effectiveFrom: "",
  effectiveUntil: "",
});
const dietaryForm = reactive({
  studentId: "",
  studentNumber: "",
  requirementCode: "",
  description: "",
  severity: "IMPORTANT",
  clinicalDocumentId: "",
  effectiveFrom: "",
  effectiveUntil: "",
});
const sessionForm = reactive({
  diningHallId: "",
  mealOptionId: "",
  serviceDate: "",
  scheduledOpensAt: "",
  scheduledClosesAt: "",
  expectedServings: null as number | null,
});
const attendanceForm = reactive({
  sessionId: "",
  studentId: "",
  studentNumber: "",
  studentName: "",
  captureChannel: "ONLINE",
  deviceId: "",
  idempotencyKey: "",
});
const reconcileForm = reactive({ countedServings: 0, reason: "", expectedVersion: 0 });

const assignmentColumns: TableColumn<StudentDiningAssignmentSummary>[] = [
  { accessorKey: "assignmentNumber", header: "Assignment" },
  { accessorKey: "studentNumber", header: "Student" },
  { accessorKey: "studentName", header: "Name" },
  { accessorKey: "academicPeriodCode", header: "Academic period" },
  { accessorKey: "diningHallCode", header: "Dining hall" },
  { accessorKey: "diningPlanCode", header: "Dining plan" },
  { accessorKey: "billingStatus", header: "Billing" },
  { accessorKey: "status", header: "Status" },
  { accessorKey: "actions", header: "" },
];
const dietaryColumns: TableColumn<StudentDietaryRequirementSummary>[] = [
  { accessorKey: "studentNumber", header: "Student" },
  { accessorKey: "requirementCode", header: "Requirement" },
  { accessorKey: "description", header: "Description" },
  { accessorKey: "severity", header: "Severity" },
  { accessorKey: "effectiveFrom", header: "Effective window" },
  { accessorKey: "status", header: "Status" },
  { accessorKey: "actions", header: "" },
];
const sessionColumns: TableColumn<MealServiceSessionSummary>[] = [
  { accessorKey: "sessionNumber", header: "Session" },
  { accessorKey: "serviceDate", header: "Service date" },
  { accessorKey: "diningHallCode", header: "Dining hall" },
  { accessorKey: "mealOptionCode", header: "Meal" },
  { accessorKey: "scheduledOpensAt", header: "Service window" },
  { accessorKey: "expectedServings", header: "Expected" },
  { accessorKey: "netAdmitted", header: "Net admitted" },
  { accessorKey: "status", header: "Status" },
  { accessorKey: "actions", header: "" },
];
const attendanceColumns: TableColumn<MealAttendanceSummary>[] = [
  { accessorKey: "eventNumber", header: "Event" },
  { accessorKey: "sessionNumber", header: "Session" },
  { accessorKey: "studentNumber", header: "Student" },
  { accessorKey: "studentName", header: "Name" },
  { accessorKey: "outcome", header: "Outcome" },
  { accessorKey: "denialReason", header: "Decision reason" },
  { accessorKey: "captureChannel", header: "Channel" },
  { accessorKey: "capturedAt", header: "Captured" },
  { accessorKey: "reversed", header: "Evidence state" },
  { accessorKey: "actions", header: "" },
];
const workflowColumns: TableColumn<DiningWorkflowEventSummary>[] = [
  { accessorKey: "occurredAt", header: "Occurred" },
  { accessorKey: "aggregateType", header: "Record type" },
  { accessorKey: "eventType", header: "Event" },
  { accessorKey: "previousState", header: "From" },
  { accessorKey: "newState", header: "To" },
  { accessorKey: "reason", header: "Decision evidence" },
];
const statisticColumns: TableColumn<DiningAttendanceStatisticSummary>[] = [
  { accessorKey: "dimension", header: "Dimension" },
  { accessorKey: "groupCode", header: "Group" },
  { accessorKey: "admitted", header: "Admitted" },
  { accessorKey: "denied", header: "Denied" },
  { accessorKey: "reversed", header: "Reversed" },
  { accessorKey: "netAdmitted", header: "Net attendance" },
];

const datasets = computed(() => [
  {
    label: "Student assignments",
    value: "assignments",
    icon: "i-lucide-users-round",
    badge: campus.count("assignments"),
  },
  {
    label: "Dietary requirements",
    value: "dietary",
    icon: "i-lucide-shield-alert",
    badge: activeDietaryCount.value,
  },
  {
    label: "Service sessions",
    value: "sessions",
    icon: "i-lucide-calendar-clock",
    badge: campus.count("sessions"),
  },
  {
    label: "Meal attendance",
    value: "attendance",
    icon: "i-lucide-scan-line",
    badge: campus.count("attendanceEvents"),
  },
  {
    label: "Attendance statistics",
    value: "statistics",
    icon: "i-lucide-chart-no-axes-column-increasing",
    badge: campus.count("attendanceStatistics"),
  },
  {
    label: "Workflow history",
    value: "history",
    icon: "i-lucide-history",
    badge: campus.count("workflowEvents"),
  },
]);
const selectedRegistrationId = ref("");
function selectRegistration(row?: ServiceRegistrationOption) {
  if (!row) return;
  registrations.value = [row];
  const value = row.studentId + ":" + row.academicPeriodId;
  if (drawerMode.value === "assignment") {
    assignmentForm.accommodationAllocationId = "";
    assignmentForm.studentId = value;
  } else if (drawerMode.value === "dietary") dietaryForm.studentId = value;
  else if (drawerMode.value === "attendance") attendanceForm.studentId = value;
}
const studentItems = computed(() =>
  registrations.value.map((item) => ({
    label: `${item.studentNumber} · ${item.studentName} · ${item.academicPeriodCode}`,
    value: `${item.studentId}:${item.academicPeriodId}`,
    registration: item,
  })),
);
const hallItems = computed(() =>
  setup.value.diningHalls
    .filter((item) => item.active)
    .map((item) => ({ label: `${item.code} · ${item.name}`, value: item.id })),
);
const planItems = computed(() =>
  setup.value.diningPlans
    .filter((item) => item.status === "ACTIVE")
    .map((item) => ({
      label: `${item.code} v${item.planVersion} · ${item.name}`,
      value: item.id,
      validFrom: item.validFrom,
      validUntil: item.validUntil,
    })),
);
const mealItems = computed(() =>
  setup.value.mealOptions
    .filter((item) => item.active)
    .map((item) => ({ label: `${item.code} · ${item.name}`, value: item.id })),
);
const openSessionItems = computed(() =>
  (defaults.value.sessions ?? [])
    .filter((item) => item.status === "OPEN")
    .map((item) => ({
      label: `${item.sessionNumber} · ${item.diningHallCode} · ${item.mealOptionCode}`,
      value: item.id,
    })),
);
const activeAssignmentCount = computed(() => campus.count("assignments", "active"));
const activeDietaryCount = computed(() => campus.count("dietaryRequirements", "active"));
const openSessionCount = computed(() => campus.count("sessions", "open"));
const todayNetAttendance = computed(() => campus.count("attendanceEvents", "today"));
const selectedAttendanceDietary = ref<StudentDietaryRequirementSummary[]>([]);
watch(
  () => attendanceForm.studentId,
  async (value) => {
    selectedAttendanceDietary.value = [];
    if (!value) return;
    try {
      const result = await requestRegisterPage<StudentDietaryRequirementSummary>(
        api,
        "/api/dining/operations/registers/dietaryRequirements",
        { ...campusScope.value, studentId: businessStudentId(value), status: "ACTIVE", size: 100 },
      );
      if (value !== attendanceForm.studentId) return;
      selectedAttendanceDietary.value = result.items;
      if (result.totalElements > result.items.length)
        await showError(
          "Additional restrictions",
          "Review all dietary requirements for the student before recording attendance.",
        );
    } catch (error) {
      await showError("Dietary requirements unavailable", api.errorMessage(error));
    }
  },
);
const drawerTitle = computed(
  () =>
    ({
      assignment: "Prepare student dining assignment",
      dietary: "Record dietary requirement",
      session: "Plan meal service session",
      attendance: "Capture meal attendance",
      reconcile: "Reconcile meal service session",
    })[drawerMode.value],
);
watch(() => assignmentForm.studentId, fillAssignmentStudent);
watch(() => dietaryForm.studentId, fillDietaryStudent);
watch(() => attendanceForm.studentId, fillAttendanceStudent);
watch(
  () => assignmentForm.diningPlanId,
  (planId) => {
    const plan = planItems.value.find((item) => item.value === planId);
    if (plan) {
      assignmentForm.effectiveFrom = plan.validFrom;
      assignmentForm.effectiveUntil = plan.validUntil ?? "";
    }
  },
);
onMounted(load);
watch(academicPeriodContext.selectedAcademicPeriodId, () => void load());

async function load() {
  loading.value = true;
  loadError.value = "";
  dependencyWarnings.value = [];
  await academicPeriodContext.ensureAcademicPeriods().catch(() => undefined);
  const [operationsResult, setupResult, registrationsResult, accommodationResult] =
    await Promise.allSettled([
      Promise.all([
        campus.load(),
        options("sessions", campusScope.value, "/api/dining/operations"),
      ]),
      Promise.all([
        options("diningHalls"),
        options("mealOptions"),
        options("diningPlans", { status: "ACTIVE" }),
      ]),
      requestRegisterPage<ServiceRegistrationOption>(
        api,
        "serviceRegistrations",
        { ...registrationScope.value, size: 1 },
        true,
      ),
      api.request("/api/accommodation/operations/counts"),
    ]);
  if (operationsResult.status === "fulfilled")
    defaults.value = { sessions: operationsResult.value[1] };
  else
    loadError.value = api.errorMessage(
      operationsResult.reason,
      "Dining operations could not be loaded.",
    );
  if (setupResult.status === "fulfilled") {
    const [diningHalls, mealOptions, diningPlans] = setupResult.value;
    Object.assign(setup.value, { diningHalls, mealOptions, diningPlans });
  } else {
    setup.value = {
      diningHalls: [],
      mealOptions: [],
      serviceTimes: [],
      diningPlans: [],
      planMeals: [],
      hallAssignmentRules: [],
      attendantAssignments: [],
    };
    dependencyWarnings.value.push(
      "Dining setup is temporarily unavailable. Existing operational records remain visible, but setup-dependent actions are disabled.",
    );
  }

  if (registrationsResult.status === "fulfilled")
    registrations.value = registrationsResult.value.items;
  else {
    registrations.value = [];
    dependencyWarnings.value.push(
      "Student Records registration data is temporarily unavailable. Existing dining operations remain visible, but student-dependent actions are disabled.",
    );
  }

  if (accommodationResult.status === "rejected") {
    dependencyWarnings.value.push(
      "Accommodation allocation data is temporarily unavailable. Dining assignments can still be prepared without an accommodation link.",
    );
  }

  loading.value = false;
}

function selectedRegistration(compositeStudentId: string) {
  return studentItems.value.find((item) => item.value === compositeStudentId)?.registration;
}
function fillAssignmentStudent(value: string) {
  const student = selectedRegistration(value);
  if (student)
    Object.assign(assignmentForm, {
      studentId: value,
      studentNumber: student.studentNumber,
      studentName: student.studentName,
      academicPeriodId: student.academicPeriodId,
      academicPeriodCode: student.academicPeriodCode,
      programmeCode: student.programmeCode,
      effectiveFrom: student.academicPeriodStartsOn,
      effectiveUntil: student.academicPeriodEndsOn,
    });
}
function fillDietaryStudent(value: string) {
  const student = selectedRegistration(value);
  if (student)
    Object.assign(dietaryForm, { studentId: value, studentNumber: student.studentNumber });
}
function fillAttendanceStudent(value: string) {
  const student = selectedRegistration(value);
  if (student)
    Object.assign(attendanceForm, {
      studentId: value,
      studentNumber: student.studentNumber,
      studentName: student.studentName,
    });
}
function businessStudentId(compositeStudentId: string) {
  return compositeStudentId.split(":")[0] ?? compositeStudentId;
}

function openCreate(mode: Exclude<DrawerMode, "reconcile">) {
  drawerMode.value = mode;
  lastAttendanceResult.value = null;
  const firstStudent = studentItems.value[0];
  selectedRegistrationId.value = firstStudent?.registration.id ?? "";
  if (mode === "assignment") {
    const registration = firstStudent?.registration;
    Object.assign(assignmentForm, {
      studentId: firstStudent?.value ?? "",
      studentNumber: registration?.studentNumber ?? "",
      studentName: registration?.studentName ?? "",
      academicPeriodId: registration?.academicPeriodId ?? "",
      academicPeriodCode: registration?.academicPeriodCode ?? "",
      programmeCode: registration?.programmeCode ?? "",
      studentGroupCode: "",
      diningHallId: hallItems.value[0]?.value ?? "",
      diningPlanId: planItems.value[0]?.value ?? "",
      accommodationAllocationId: "",
      effectiveFrom: registration?.academicPeriodStartsOn ?? "",
      effectiveUntil: registration?.academicPeriodEndsOn ?? "",
    });
  }
  if (mode === "dietary") {
    const registration = firstStudent?.registration;
    Object.assign(dietaryForm, {
      studentId: firstStudent?.value ?? "",
      studentNumber: registration?.studentNumber ?? "",
      requirementCode: "",
      description: "",
      severity: "IMPORTANT",
      clinicalDocumentId: "",
      effectiveFrom: new Date().toISOString().slice(0, 10),
      effectiveUntil: "",
    });
  }
  if (mode === "session")
    Object.assign(sessionForm, {
      diningHallId: hallItems.value[0]?.value ?? "",
      mealOptionId: mealItems.value[0]?.value ?? "",
      serviceDate: new Date().toISOString().slice(0, 10),
      scheduledOpensAt: "",
      scheduledClosesAt: "",
      expectedServings: null,
    });
  if (mode === "attendance") {
    const registration = firstStudent?.registration;
    Object.assign(attendanceForm, {
      sessionId: openSessionItems.value[0]?.value ?? "",
      studentId: firstStudent?.value ?? "",
      studentNumber: registration?.studentNumber ?? "",
      studentName: registration?.studentName ?? "",
      captureChannel: "ONLINE",
      deviceId: "",
      idempotencyKey: newIdempotencyKey(),
    });
  }
  drawerOpen.value = true;
}

function openReconcile(session: MealServiceSessionSummary) {
  selectedSession.value = session;
  drawerMode.value = "reconcile";
  Object.assign(reconcileForm, {
    countedServings: session.netAdmitted,
    reason: "",
    expectedVersion: session.version,
  });
  drawerOpen.value = true;
}

async function submitDrawer() {
  saving.value = true;
  try {
    if (drawerMode.value === "assignment")
      await api.request("/api/dining/operations/assignments", {
        method: "POST",
        body: {
          ...assignmentForm,
          studentId: businessStudentId(assignmentForm.studentId),
          studentGroupCode: assignmentForm.studentGroupCode || null,
          accommodationAllocationId: assignmentForm.accommodationAllocationId || null,
        },
      });
    if (drawerMode.value === "dietary")
      await api.request("/api/dining/operations/dietary-requirements", {
        method: "POST",
        body: {
          ...dietaryForm,
          studentId: businessStudentId(dietaryForm.studentId),
          clinicalDocumentId: dietaryForm.clinicalDocumentId || null,
          effectiveUntil: dietaryForm.effectiveUntil || null,
        },
      });
    if (drawerMode.value === "session")
      await api.request("/api/dining/operations/sessions", {
        method: "POST",
        body: {
          ...sessionForm,
          scheduledOpensAt: new Date(sessionForm.scheduledOpensAt).toISOString(),
          scheduledClosesAt: new Date(sessionForm.scheduledClosesAt).toISOString(),
        },
      });
    if (drawerMode.value === "reconcile" && selectedSession.value)
      await api.request(`/api/dining/operations/sessions/${selectedSession.value.id}/reconcile`, {
        method: "POST",
        body: reconcileForm,
      });
    if (drawerMode.value === "attendance") {
      lastAttendanceResult.value = await api.request<MealAttendanceSummary>(
        "/api/dining/operations/attendance",
        {
          method: "POST",
          body: {
            ...attendanceForm,
            studentId: businessStudentId(attendanceForm.studentId),
            deviceId: attendanceForm.deviceId || null,
          },
        },
      );
      attendanceForm.idempotencyKey = newIdempotencyKey();
      toast.add({
        title:
          lastAttendanceResult.value.outcome === "ADMITTED"
            ? "Meal access admitted"
            : "Meal access denied",
        description: lastAttendanceResult.value.denialReason ?? undefined,
        color: lastAttendanceResult.value.outcome === "ADMITTED" ? "success" : "error",
        icon:
          lastAttendanceResult.value.outcome === "ADMITTED"
            ? "i-lucide-circle-check"
            : "i-lucide-ban",
      });
      await load();
      return;
    }
    drawerOpen.value = false;
    toast.add({
      title: "Dining operation recorded",
      color: "success",
      icon: "i-lucide-circle-check",
    });
    await load();
  } catch (error) {
    await showError("Dining operation failed", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function evidenceAction(
  titleText: string,
  confirmText: string,
  endpoint: string,
  expectedVersion: number,
  extraBody: Record<string, unknown> = {},
) {
  const result = await Swal.fire({
    title: titleText,
    input: "textarea",
    inputLabel: "Decision evidence",
    inputPlaceholder: "Record the reason, authority, and relevant operational context…",
    showCancelButton: true,
    confirmButtonText: confirmText,
    confirmButtonColor: "var(--color-uzazure-600)",
    inputValidator: (value) => (value.trim() ? undefined : "Decision evidence is required."),
  });
  if (!result.isConfirmed) return false;
  await api.request(endpoint, {
    method: "POST",
    body: { ...extraBody, reason: result.value, expectedVersion },
  });
  return true;
}

async function assignmentAction(
  assignment: StudentDiningAssignmentSummary,
  action: "activate" | "suspend" | "resume" | "end" | "cancel",
) {
  actionRecordId.value = assignment.id;
  try {
    if (
      await evidenceAction(
        `${title(action)} dining assignment`,
        title(action),
        `/api/dining/operations/assignments/${assignment.id}/${action}`,
        assignment.version,
      )
    ) {
      const completedAction = {
        activate: "activated",
        suspend: "suspended",
        resume: "resumed",
        end: "ended",
        cancel: "cancelled",
      }[action];
      toast.add({ title: `Assignment ${completedAction}`, color: "success" });
      await load();
    }
  } catch (error) {
    await showError("Assignment action failed", api.errorMessage(error));
  } finally {
    actionRecordId.value = null;
  }
}

async function dietaryAction(
  requirement: StudentDietaryRequirementSummary,
  targetStatus: "RESOLVED" | "EXPIRED",
) {
  actionRecordId.value = requirement.id;
  try {
    if (
      await evidenceAction(
        `${title(targetStatus)} dietary requirement`,
        title(targetStatus),
        `/api/dining/operations/dietary-requirements/${requirement.id}/resolve`,
        requirement.version,
        { targetStatus },
      )
    ) {
      toast.add({ title: `Dietary requirement ${targetStatus.toLowerCase()}`, color: "success" });
      await load();
    }
  } catch (error) {
    await showError("Dietary action failed", api.errorMessage(error));
  } finally {
    actionRecordId.value = null;
  }
}

async function sessionAction(session: MealServiceSessionSummary, action: "open" | "close") {
  actionRecordId.value = session.id;
  try {
    if (
      await evidenceAction(
        `${title(action)} meal service`,
        title(action),
        `/api/dining/operations/sessions/${session.id}/${action}`,
        session.version,
      )
    ) {
      toast.add({
        title: `Meal service ${action === "open" ? "opened" : "closed"}`,
        color: "success",
      });
      await load();
    }
  } catch (error) {
    await showError("Meal service action failed", api.errorMessage(error));
  } finally {
    actionRecordId.value = null;
  }
}

async function reverseAttendance(event: MealAttendanceSummary) {
  const result = await Swal.fire({
    title: "Reverse meal attendance evidence",
    icon: "warning",
    input: "textarea",
    inputLabel: "Reversal reason",
    inputPlaceholder: "Record why the original attendance event is invalid…",
    showCancelButton: true,
    confirmButtonText: "Record reversal",
    confirmButtonColor: "#b91c1c",
    inputValidator: (value) => (value.trim() ? undefined : "A reversal reason is required."),
  });
  if (!result.isConfirmed) return;
  actionRecordId.value = event.id;
  try {
    await api.request(`/api/dining/operations/attendance/${event.id}/reverse`, {
      method: "POST",
      body: { reasonCode: "OPERATOR_CORRECTION", reason: result.value },
    });
    toast.add({ title: "Attendance reversal recorded", color: "success" });
    await load();
  } catch (error) {
    await showError("Attendance could not be reversed", api.errorMessage(error));
  } finally {
    actionRecordId.value = null;
  }
}

function newIdempotencyKey() {
  return (
    globalThis.crypto?.randomUUID?.() ?? `meal-${Date.now()}-${Math.random().toString(16).slice(2)}`
  );
}
function title(value: string) {
  return value
    .replaceAll("-", "_")
    .split("_")
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1).toLowerCase())
    .join(" ");
}
function formatDateTime(value: string | null) {
  return value
    ? new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium", timeStyle: "short" }).format(
        new Date(value),
      )
    : "—";
}
function statusTone(status: string): "success" | "warning" | "error" | "neutral" | "primary" {
  return ["ACTIVE", "OPEN", "ADMITTED", "RECONCILED"].includes(status)
    ? "success"
    : ["DRAFT", "PLANNED", "SUSPENDED", "IMPORTANT"].includes(status)
      ? "warning"
      : ["DENIED", "CRITICAL", "CANCELLED"].includes(status)
        ? "error"
        : "neutral";
}
</script>

<template>
  <UDashboardPanel id="dining-operations">
    <template #header
      ><UDashboardNavbar title="Dining operations"
        ><template #leading><UDashboardSidebarCollapse /></template
        ><template #right
          ><UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading || campus.loading.value"
            @click="load" /></template></UDashboardNavbar
    ></template>
    <template #body>
      <div class="space-y-5">
        <div class="grid gap-3 sm:grid-cols-4">
          <EmhareKpiCard
            label="Active assignments"
            :value="activeAssignmentCount"
            icon="i-lucide-users-round"
            tone="primary"
          /><EmhareKpiCard
            label="Active dietary controls"
            :value="activeDietaryCount"
            icon="i-lucide-shield-alert"
            :tone="activeDietaryCount ? 'warning' : 'neutral'"
          /><EmhareKpiCard
            label="Open meal sessions"
            :value="openSessionCount"
            icon="i-lucide-calendar-clock"
            tone="success"
          /><EmhareKpiCard
            label="Today's net attendance"
            :value="todayNetAttendance"
            icon="i-lucide-scan-line"
            tone="neutral"
          />
        </div>
        <UAlert
          color="primary"
          variant="soft"
          icon="i-lucide-shield-check"
          title="Auditable meal access"
          description="The service decides entitlement at capture time. Attendance is immutable; corrections create compensating reversal evidence. Assignments, dietary controls, and sessions preserve workflow decisions."
        />
        <UAlert
          v-if="loadError || campus.error.value"
          color="error"
          variant="soft"
          icon="i-lucide-circle-alert"
          title="Dining operations unavailable"
          :description="loadError || campus.error.value"
        />
        <UAlert
          v-if="dependencyWarnings.length"
          color="warning"
          variant="soft"
          icon="i-lucide-triangle-alert"
          title="Limited integration availability"
          :description="dependencyWarnings.join(' ')"
        />
        <UTabs
          v-model="activeDataset"
          :items="datasets"
          :content="false"
          color="primary"
          variant="pill"
        />

        <EmhareRegisterPanel
          v-if="activeDataset === 'assignments'"
          title="Student dining assignments"
          description="Period-bound, hall-specific student entitlements with maker-checker activation."
          :record-count="campus.count('assignments')"
          ><template #actions
            ><EmhareGuidedActionButton
              label="Prepare assignment"
              icon="i-lucide-plus"
              guidance-title="Dining assignment setup required"
              :guidance-instructions="[
                ...(!studentItems.length ? ['Convert or activate at least one student.'] : []),
                ...(!hallItems.length ? ['Create an active dining hall.'] : []),
                ...(!planItems.length ? ['Activate a dining plan.'] : []),
              ]"
              @click="openCreate('assignment')" /></template
          ><EmharePaginatedTable
            record-kind="student-dining-assignments"
            record-column="assignmentNumber"
            :data="register.assignments"
            :load-page="campus.loadPage"
            :total-records="campus.count('assignments')"
            :columns="assignmentColumns"
            :loading="loading || campus.loading.value"
            ><template #billingStatus-cell="{ row }"
              ><EmhareStatusPill
                :label="title(row.original.billingStatus)"
                :tone="statusTone(row.original.billingStatus)" /></template
            ><template #status-cell="{ row }"
              ><EmhareStatusPill
                :label="title(row.original.status)"
                :tone="statusTone(row.original.status)" /></template
            ><template #actions-cell="{ row }"
              ><div class="flex justify-end gap-1">
                <UButton
                  v-if="row.original.status === 'DRAFT'"
                  label="Activate"
                  size="xs"
                  icon="i-lucide-stamp"
                  :loading="actionRecordId === row.original.id"
                  @click="assignmentAction(row.original, 'activate')"
                /><UButton
                  v-if="row.original.status === 'ACTIVE'"
                  label="Suspend"
                  size="xs"
                  color="warning"
                  variant="soft"
                  @click="assignmentAction(row.original, 'suspend')"
                /><UButton
                  v-if="row.original.status === 'SUSPENDED'"
                  label="Resume"
                  size="xs"
                  @click="assignmentAction(row.original, 'resume')"
                /><UDropdownMenu
                  v-if="['DRAFT', 'ACTIVE', 'SUSPENDED'].includes(row.original.status)"
                  :items="[
                    [
                      {
                        label: 'End assignment',
                        icon: 'i-lucide-circle-stop',
                        onSelect: () => assignmentAction(row.original, 'end'),
                      },
                      {
                        label: 'Cancel assignment',
                        icon: 'i-lucide-ban',
                        color: 'error',
                        onSelect: () => assignmentAction(row.original, 'cancel'),
                      },
                    ],
                  ]"
                  ><UButton icon="i-lucide-ellipsis" size="xs" color="neutral" variant="ghost"
                /></UDropdownMenu></div></template></EmharePaginatedTable
        ></EmhareRegisterPanel>

        <EmhareRegisterPanel
          v-if="activeDataset === 'dietary'"
          title="Dietary requirements"
          description="Time-bound meal safety controls, with clinical document linkage where supplied."
          :record-count="campus.count('dietaryRequirements')"
          ><template #actions
            ><EmhareGuidedActionButton
              label="Record requirement"
              icon="i-lucide-plus"
              guidance-title="Dietary requirement setup required"
              :guidance-instructions="
                studentItems.length
                  ? []
                  : [
                      'Convert or activate at least one student before recording a dietary requirement.',
                    ]
              "
              @click="openCreate('dietary')" /></template
          ><EmharePaginatedTable
            record-kind="dietary-requirements"
            record-column="studentNumber"
            :data="register.dietaryRequirements"
            :load-page="campus.loadPage"
            :total-records="campus.count('dietaryRequirements')"
            :columns="dietaryColumns"
            :loading="loading || campus.loading.value"
            ><template #severity-cell="{ row }"
              ><EmhareStatusPill
                :label="title(row.original.severity)"
                :tone="statusTone(row.original.severity)" /></template
            ><template #effectiveFrom-cell="{ row }"
              >{{ row.original.effectiveFrom }} –
              {{ row.original.effectiveUntil || "Open-ended" }}</template
            ><template #status-cell="{ row }"
              ><EmhareStatusPill
                :label="title(row.original.status)"
                :tone="statusTone(row.original.status)" /></template
            ><template #actions-cell="{ row }"
              ><UDropdownMenu
                v-if="row.original.status === 'ACTIVE'"
                :items="[
                  [
                    {
                      label: 'Resolve',
                      icon: 'i-lucide-circle-check',
                      onSelect: () => dietaryAction(row.original, 'RESOLVED'),
                    },
                    {
                      label: 'Expire',
                      icon: 'i-lucide-calendar-x',
                      onSelect: () => dietaryAction(row.original, 'EXPIRED'),
                    },
                  ],
                ]"
                ><UButton
                  label="Update state"
                  icon="i-lucide-ellipsis"
                  size="xs"
                  color="neutral"
                  variant="ghost" /></UDropdownMenu></template></EmharePaginatedTable
        ></EmhareRegisterPanel>

        <EmhareRegisterPanel
          v-if="activeDataset === 'sessions'"
          title="Meal service sessions"
          description="Controlled meal windows with maker-checker opening, closing, and reconciliation."
          :record-count="campus.count('sessions')"
          ><template #actions
            ><EmhareGuidedActionButton
              label="Plan session"
              icon="i-lucide-plus"
              guidance-title="Meal session setup required"
              :guidance-instructions="[
                ...(!hallItems.length ? ['Create an active dining hall.'] : []),
                ...(!mealItems.length ? ['Create an active meal option.'] : []),
              ]"
              @click="openCreate('session')" /></template
          ><EmharePaginatedTable
            record-kind="meal-service-sessions"
            record-column="sessionNumber"
            :data="register.sessions"
            :load-page="campus.loadPage"
            :total-records="campus.count('sessions')"
            :columns="sessionColumns"
            :loading="loading || campus.loading.value"
            ><template #scheduledOpensAt-cell="{ row }"
              >{{ formatDateTime(row.original.scheduledOpensAt) }} –
              {{ formatDateTime(row.original.scheduledClosesAt) }}</template
            ><template #status-cell="{ row }"
              ><EmhareStatusPill
                :label="title(row.original.status)"
                :tone="statusTone(row.original.status)" /></template
            ><template #actions-cell="{ row }"
              ><div class="flex justify-end gap-1">
                <UButton
                  v-if="row.original.status === 'PLANNED'"
                  label="Open"
                  icon="i-lucide-door-open"
                  size="xs"
                  @click="sessionAction(row.original, 'open')"
                /><UButton
                  v-if="row.original.status === 'OPEN'"
                  label="Close"
                  icon="i-lucide-door-closed"
                  size="xs"
                  color="warning"
                  variant="soft"
                  @click="sessionAction(row.original, 'close')"
                /><UButton
                  v-if="row.original.status === 'CLOSED'"
                  label="Reconcile"
                  icon="i-lucide-scale"
                  size="xs"
                  @click="openReconcile(row.original)"
                /></div></template></EmharePaginatedTable
        ></EmhareRegisterPanel>

        <EmhareRegisterPanel
          v-if="activeDataset === 'attendance'"
          title="Meal attendance evidence"
          description="Append-only admission and denial decisions. Reversals remain separately auditable."
          :record-count="campus.count('attendanceEvents')"
          ><template #actions
            ><EmhareGuidedActionButton
              label="Capture attendance"
              icon="i-lucide-scan-line"
              guidance-title="Meal attendance is not ready"
              :guidance-instructions="[
                ...(!openSessionItems.length ? ['Open a planned meal service session.'] : []),
                ...(!studentItems.length ? ['Convert or activate at least one student.'] : []),
              ]"
              @click="openCreate('attendance')" /></template
          ><EmharePaginatedTable
            record-kind="meal-attendance-events"
            record-column="eventNumber"
            :data="register.attendanceEvents"
            :load-page="campus.loadPage"
            :total-records="campus.count('attendanceEvents')"
            :columns="attendanceColumns"
            :loading="loading || campus.loading.value"
            ><template #outcome-cell="{ row }"
              ><EmhareStatusPill
                :label="title(row.original.outcome)"
                :tone="statusTone(row.original.outcome)" /></template
            ><template #captureChannel-cell="{ row }">{{
              title(row.original.captureChannel)
            }}</template
            ><template #capturedAt-cell="{ row }">{{
              formatDateTime(row.original.capturedAt)
            }}</template
            ><template #reversed-cell="{ row }"
              ><EmhareStatusPill
                :label="row.original.reversed ? 'Reversed' : 'Effective'"
                :tone="row.original.reversed ? 'warning' : 'success'" /></template
            ><template #actions-cell="{ row }"
              ><UButton
                v-if="!row.original.reversed"
                label="Reverse"
                icon="i-lucide-undo-2"
                size="xs"
                color="error"
                variant="ghost"
                :loading="actionRecordId === row.original.id"
                @click="reverseAttendance(row.original)" /></template></EmharePaginatedTable
        ></EmhareRegisterPanel>

        <EmhareRegisterPanel
          v-if="activeDataset === 'statistics'"
          title="Attendance statistics"
          description="PostgreSQL-aggregated totals by hall, meal, academic period, programme, and student group. Net attendance excludes reversals."
          :record-count="campus.count('attendanceStatistics')"
          ><EmharePaginatedTable
            :data="register.attendanceStatistics"
            :load-page="campus.loadPage"
            :total-records="campus.count('attendanceStatistics')"
            :columns="statisticColumns"
            :loading="loading || campus.loading.value"
            ><template #dimension-cell="{ row }">{{
              title(row.original.dimension)
            }}</template></EmharePaginatedTable
          ></EmhareRegisterPanel
        >
        <EmhareRegisterPanel
          v-if="activeDataset === 'history'"
          title="Dining workflow history"
          description="State changes and their recorded decision evidence."
          :record-count="campus.count('workflowEvents')"
          ><EmharePaginatedTable
            record-kind="dining-workflow-events"
            record-column="occurredAt"
            :data="register.workflowEvents"
            :load-page="campus.loadPage"
            :total-records="campus.count('workflowEvents')"
            :columns="workflowColumns"
            :loading="loading || campus.loading.value"
            ><template #occurredAt-cell="{ row }">{{
              formatDateTime(row.original.occurredAt)
            }}</template
            ><template #aggregateType-cell="{ row }">{{
              title(row.original.aggregateType)
            }}</template
            ><template #eventType-cell="{ row }">{{ title(row.original.eventType) }}</template
            ><template #previousState-cell="{ row }">{{
              row.original.previousState ? title(row.original.previousState) : "Created"
            }}</template
            ><template #newState-cell="{ row }"
              ><EmhareStatusPill
                :label="title(row.original.newState)"
                :tone="statusTone(row.original.newState)" /></template></EmharePaginatedTable
        ></EmhareRegisterPanel>
      </div>
    </template>
  </UDashboardPanel>

  <EmhareRecordDrawer
    v-model:open="drawerOpen"
    presentation="page"
    :title="drawerTitle"
    description="Complete the controlled operation. State-changing actions require explicit evidence."
    :busy="saving"
    :submit-label="
      drawerMode === 'attendance'
        ? 'Evaluate access'
        : drawerMode === 'reconcile'
          ? 'Reconcile session'
          : 'Save record'
    "
    :submit-icon="drawerMode === 'attendance' ? 'i-lucide-scan-line' : 'i-lucide-save'"
    @submit="submitDrawer"
  >
    <div v-if="drawerMode === 'assignment'" class="grid gap-4 sm:grid-cols-2">
      <UAlert
        color="warning"
        variant="soft"
        icon="i-lucide-shield-check"
        title="Maker-checker controlled"
        description="A second authorised operator must activate the prepared assignment."
        class="sm:col-span-2"
      /><UFormField label="Confirmed student registration" required class="sm:col-span-2"
        ><EmhareRemoteSelect
          role="combobox"
          aria-label="Confirmed student registration"
          v-model="selectedRegistrationId"
          resource="serviceRegistrations"
          :params="registrationScope"
          @selected="selectRegistration"
          class="w-full" /></UFormField
      ><UFormField label="Programme" required
        ><UInput v-model="assignmentForm.programmeCode" readonly class="w-full" /></UFormField
      ><UFormField label="Student group" hint="Optional"
        ><UInput
          v-model="assignmentForm.studentGroupCode"
          class="w-full"
          placeholder="COHORT-A" /></UFormField
      ><UFormField label="Dining hall" required
        ><EmhareRemoteSelect
          role="combobox"
          aria-label="Dining hall"
          v-model="assignmentForm.diningHallId"
          resource="/api/dining/setup/lookups/diningHalls"
          class="w-full" /></UFormField
      ><UFormField label="Dining plan" required
        ><EmhareRemoteSelect
          role="combobox"
          aria-label="Dining plan"
          v-model="assignmentForm.diningPlanId"
          resource="/api/dining/setup/lookups/diningPlans"
          :params="{ status: 'ACTIVE' }"
          @selected="setup.diningPlans = $event ? [$event] : []"
          :format-label="(row) => row.code + ' v' + row.planVersion + ' · ' + row.name"
          class="w-full" /></UFormField
      ><UFormField label="Effective from" required
        ><UInput v-model="assignmentForm.effectiveFrom" type="date" class="w-full" /></UFormField
      ><UFormField label="Effective until" required
        ><UInput v-model="assignmentForm.effectiveUntil" type="date" class="w-full" /></UFormField
      ><UFormField label="Accommodation allocation" hint="Optional" class="sm:col-span-2"
        ><EmhareRemoteSelect
          v-model="assignmentForm.accommodationAllocationId"
          resource="/api/accommodation/operations/lookups/allocations"
          :params="{ ...registrationScope, studentId: businessStudentId(assignmentForm.studentId) }"
          :key="assignmentForm.studentId"
          :disabled="!assignmentForm.studentId"
          :format-label="
            (row) =>
              row.allocationNumber +
              ' · ' +
              row.studentNumber +
              ' · ' +
              row.residenceHallCode +
              '/' +
              row.roomCode
          "
          aria-label="Accommodation allocation"
          placeholder="Search active allocations"
          class="w-full"
      /></UFormField>
    </div>
    <div v-else-if="drawerMode === 'dietary'" class="grid gap-4 sm:grid-cols-2">
      <UFormField label="Confirmed student registration" required class="sm:col-span-2"
        ><EmhareRemoteSelect
          role="combobox"
          aria-label="Confirmed student registration"
          v-model="selectedRegistrationId"
          resource="serviceRegistrations"
          :params="registrationScope"
          @selected="selectRegistration"
          class="w-full" /></UFormField
      ><UFormField label="Requirement code" required
        ><UInput
          v-model="dietaryForm.requirementCode"
          class="w-full"
          placeholder="NUT-ALLERGY" /></UFormField
      ><UFormField label="Severity" required
        ><USelect
          v-model="dietaryForm.severity"
          :items="
            ['INFORMATION', 'IMPORTANT', 'CRITICAL'].map((value) => ({
              label: title(value),
              value,
            }))
          "
          value-key="value"
          class="w-full" /></UFormField
      ><UFormField label="Description" required class="sm:col-span-2"
        ><UTextarea v-model="dietaryForm.description" class="w-full" /></UFormField
      ><UFormField label="Effective from" required
        ><UInput v-model="dietaryForm.effectiveFrom" type="date" class="w-full" /></UFormField
      ><UFormField label="Effective until"
        ><UInput v-model="dietaryForm.effectiveUntil" type="date" class="w-full" /></UFormField
      ><UFormField label="Clinical document ID" hint="Optional" class="sm:col-span-2"
        ><UInput v-model="dietaryForm.clinicalDocumentId" class="w-full"
      /></UFormField>
    </div>
    <div v-else-if="drawerMode === 'session'" class="grid gap-4 sm:grid-cols-2">
      <UAlert
        color="warning"
        variant="soft"
        icon="i-lucide-shield-check"
        title="Maker-checker controlled"
        description="The operator who plans this session cannot open it."
        class="sm:col-span-2"
      /><UFormField label="Dining hall" required
        ><EmhareRemoteSelect
          role="combobox"
          aria-label="Dining hall"
          v-model="sessionForm.diningHallId"
          resource="/api/dining/setup/lookups/diningHalls"
          class="w-full" /></UFormField
      ><UFormField label="Meal option" required
        ><EmhareRemoteSelect
          role="combobox"
          aria-label="Meal option"
          v-model="sessionForm.mealOptionId"
          resource="/api/dining/setup/lookups/mealOptions"
          class="w-full" /></UFormField
      ><UFormField label="Service date" required
        ><UInput v-model="sessionForm.serviceDate" type="date" class="w-full" /></UFormField
      ><UFormField label="Expected servings"
        ><UInput
          v-model.number="sessionForm.expectedServings"
          type="number"
          min="0"
          class="w-full" /></UFormField
      ><UFormField label="Scheduled opening" required
        ><UInput
          v-model="sessionForm.scheduledOpensAt"
          type="datetime-local"
          class="w-full" /></UFormField
      ><UFormField label="Scheduled closing" required
        ><UInput v-model="sessionForm.scheduledClosesAt" type="datetime-local" class="w-full"
      /></UFormField>
    </div>
    <div v-else-if="drawerMode === 'attendance'" class="space-y-4">
      <UAlert
        v-if="lastAttendanceResult"
        :color="lastAttendanceResult.outcome === 'ADMITTED' ? 'success' : 'error'"
        variant="solid"
        :icon="
          lastAttendanceResult.outcome === 'ADMITTED' ? 'i-lucide-circle-check' : 'i-lucide-ban'
        "
        :title="`Access ${lastAttendanceResult.outcome.toLowerCase()}`"
        :description="
          lastAttendanceResult.denialReason ||
          `${lastAttendanceResult.eventNumber} recorded successfully.`
        "
      /><UAlert
        v-for="requirement in selectedAttendanceDietary"
        :key="requirement.id"
        :color="requirement.severity === 'CRITICAL' ? 'error' : 'warning'"
        variant="soft"
        icon="i-lucide-shield-alert"
        :title="`${title(requirement.severity)} dietary control · ${requirement.requirementCode}`"
        :description="requirement.description"
      />
      <div class="grid gap-4 sm:grid-cols-2">
        <UFormField label="Open meal session" required class="sm:col-span-2"
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Open meal session"
            v-model="attendanceForm.sessionId"
            resource="/api/dining/operations/lookups/sessions"
            :params="campusScope"
            :format-label="
              (row) => row.sessionNumber + ' · ' + row.diningHallCode + ' · ' + row.mealOptionCode
            "
            class="w-full" /></UFormField
        ><UFormField label="Confirmed student registration" required class="sm:col-span-2"
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Confirmed student registration"
            v-model="selectedRegistrationId"
            resource="serviceRegistrations"
            :params="registrationScope"
            @selected="selectRegistration"
            class="w-full" /></UFormField
        ><UFormField label="Capture channel" required
          ><USelect
            v-model="attendanceForm.captureChannel"
            :items="
              ['ONLINE', 'OFFLINE_SYNC', 'MANUAL'].map((value) => ({ label: title(value), value }))
            "
            value-key="value"
            class="w-full" /></UFormField
        ><UFormField label="Device ID"
          ><UInput v-model="attendanceForm.deviceId" class="w-full" /></UFormField
        ><UFormField
          label="Idempotency key"
          description="Prevents duplicate meal capture during retries."
          class="sm:col-span-2"
          ><UInput v-model="attendanceForm.idempotencyKey" readonly class="w-full"
        /></UFormField>
      </div>
    </div>
    <div v-else class="grid gap-4 sm:grid-cols-2">
      <UAlert
        color="primary"
        variant="soft"
        icon="i-lucide-scale"
        :title="selectedSession?.sessionNumber"
        :description="`${selectedSession?.netAdmitted ?? 0} net admitted from immutable attendance evidence.`"
        class="sm:col-span-2"
      /><UFormField label="Counted servings" required
        ><UInput
          v-model.number="reconcileForm.countedServings"
          type="number"
          min="0"
          class="w-full"
      /></UFormField>
      <div />
      <UFormField label="Reconciliation evidence" required class="sm:col-span-2"
        ><UTextarea
          v-model="reconcileForm.reason"
          class="w-full"
          placeholder="Explain variances and the physical count method…"
      /></UFormField>
    </div>
  </EmhareRecordDrawer>
</template>
