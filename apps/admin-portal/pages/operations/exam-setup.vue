<script setup lang="ts">
import { useCampusRegister } from "@emhare/portal-shell/composables/useCampusRegister";

import { requestRegisterPage } from "@emhare/portal-shell/utils/register-page";

import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";

import EmhareWorkspaceSummary from "@emhare/portal-shell/components/display/EmhareWorkspaceSummary.vue";
import Swal from "sweetalert2";
import type {
  ExamRequirementSummary,
  ExamSessionSummary,
  ExamSetupRegister,
  ExamVenueSummary,
} from "@emhare/portal-shell/types/exams";

definePageMeta({ layout: "dashboard" });
const api = useEmhareApi();
const toast = useToast();
const { showError } = useEmhareConfirm();
const academicPeriodContext = useAcademicPeriodContext();
const register = ref<ExamSetupRegister>({
  venueTypes: [],
  venues: [],
  sessions: [],
  requirements: [],
});
const activeDataset = ref<"sessions" | "venues" | "venue-types" | "requirements">("sessions");
const campusScope = computed(() => ({
  academicPeriodId: academicPeriodContext.selectedAcademicPeriodId.value,
}));
const campus = useCampusRegister(
  api,
  "/api/exams/setup",
  register,
  activeDataset,
  {
    sessions: "sessions",
    "venue-types": "venueTypes",
    venues: "venues",
    requirements: "requirements",
  },
  () => campusScope.value,
  {
    "exam-sessions": "sessions",
    "exam-venues": "venues",
    "module-exam-requirements": "requirements",
  },
);

const loading = ref(false);
const saving = ref(false);

const modal = ref<
  "venueType" | "venue" | "session" | "slot" | "availability" | "requirement" | null
>(null);
const selectedSession = ref<ExamSessionSummary | null>(null);
const selectedVenue = ref<ExamVenueSummary | null>(null);
const venueTypeForm = reactive({ code: "", name: "", description: "" });
const venueForm = reactive({
  venueTypeId: "",
  code: "",
  name: "",
  campusName: "",
  buildingName: "",
  roomName: "",
  examinationCapacity: 1,
  accessibilityNotes: "",
});
const sessionForm = reactive({
  academicPeriodId: "",
  code: "",
  name: "",
  assessmentType: "FINAL_EXAM",
  startsOn: "",
  endsOn: "",
});
const slotForm = reactive({ code: "", startsAt: "", endsAt: "" });
const availabilityForm = reactive({
  availableFrom: "",
  availableUntil: "",
  notes: "",
});
const requirementForm = reactive({
  academicPeriodId: "",
  moduleId: "",
  durationMinutes: 180,
  readingTimeMinutes: 15,
  requiredVenueTypeId: "",
  specialRequirements: "",
});

const approvedSessions = computed(() => campus.count("sessions", "approved"));
const approvedRequirements = computed(() => campus.count("requirements", "approved"));
const availableCapacity = computed(() => campus.count("venues", "capacity"));
const datasetTabs = computed(() => [
  {
    label: "Sessions",
    value: "sessions",
    icon: "i-lucide-calendar-days",
    badge: campus.count("sessions"),
  },
  {
    label: "Venues",
    value: "venues",
    icon: "i-lucide-building-2",
    badge: campus.count("venues"),
  },
  {
    label: "Venue types",
    value: "venue-types",
    icon: "i-lucide-tags",
    badge: campus.count("venueTypes"),
  },
  {
    label: "Module requirements",
    value: "requirements",
    icon: "i-lucide-file-check-2",
    badge: campus.count("requirements"),
  },
]);
onMounted(load);
watch(academicPeriodContext.selectedAcademicPeriodId, () => void load());

async function load() {
  loading.value = true;
  try {
    expanded.value = "";
    ++detailRequest;
    await campus.load();
  } catch (error) {
    await showError("Exam setup could not be loaded", api.errorMessage(error));
  } finally {
    loading.value = false;
  }
}
async function save(path: string, body: Record<string, unknown>, success: string) {
  saving.value = true;
  try {
    await api.request(path, { method: "POST", body });
    modal.value = null;
    await load();
    toast.add({ title: success, color: "success" });
  } catch (error) {
    await showError(`${success} could not be completed`, api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}
async function createVenueType() {
  await save("/api/exams/setup/venue-types", venueTypeForm, "Venue type created");
}
async function createVenue() {
  await save("/api/exams/setup/venues", venueForm, "Exam venue created");
}
async function createSession() {
  const period =
    sessionForm.academicPeriodId &&
    (
      await requestRegisterPage<{ code: string }>(
        api,
        "academicPeriods",
        { id: sessionForm.academicPeriodId, status: "OPEN", size: 1 },
        true,
      )
    ).items[0];
  if (!period) return showError("Academic period required", "Select an open academic period.");
  await save(
    "/api/exams/setup/sessions",
    { ...sessionForm, academicPeriodCode: period.code },
    "Draft exam session created",
  );
}
async function createRequirement() {
  const module =
    requirementForm.moduleId &&
    (
      await requestRegisterPage<{ code: string; name: string }>(
        api,
        "modules",
        { id: requirementForm.moduleId, status: "ACTIVE", size: 1 },
        true,
      )
    ).items[0];
  if (!module) return showError("Module required", "Select an active Module.");
  await save(
    "/api/exams/setup/requirements",
    {
      ...requirementForm,
      moduleCode: module.code,
      moduleName: module.name,
      requiredVenueTypeId: requirementForm.requiredVenueTypeId || null,
    },
    "Draft Module requirement created",
  );
}
async function addSlot() {
  if (selectedSession.value)
    await save(
      `/api/exams/setup/sessions/${selectedSession.value.id}/slots`,
      {
        code: slotForm.code,
        startsAt: new Date(slotForm.startsAt).toISOString(),
        endsAt: new Date(slotForm.endsAt).toISOString(),
      },
      "Exam slot added",
    );
}
async function addAvailability() {
  if (selectedVenue.value)
    await save(
      `/api/exams/setup/venues/${selectedVenue.value.id}/availability`,
      {
        availableFrom: new Date(availabilityForm.availableFrom).toISOString(),
        availableUntil: new Date(availabilityForm.availableUntil).toISOString(),
        notes: availabilityForm.notes,
      },
      "Venue availability added",
    );
}
function openSlot(session: ExamSessionSummary) {
  selectedSession.value = session;
  Object.assign(slotForm, {
    code: "",
    startsAt: `${session.startsOn}T08:00`,
    endsAt: `${session.startsOn}T12:00`,
  });
  modal.value = "slot";
}
function openAvailability(venue: ExamVenueSummary) {
  selectedVenue.value = venue;
  Object.assign(availabilityForm, {
    availableFrom: "",
    availableUntil: "",
    notes: "",
  });
  modal.value = "availability";
}
async function approve(
  kind: "sessions" | "requirements",
  item: ExamSessionSummary | ExamRequirementSummary,
) {
  const result = await Swal.fire({
    title: kind === "sessions" ? "Approve exam session?" : "Approve Module exam requirement?",
    text:
      kind === "sessions"
        ? "Approval locks the session window and slot plan for timetable generation."
        : "Approval creates the authoritative duration and venue requirement version.",
    input: "textarea",
    inputLabel: "Approval reason",
    icon: "question",
    showCancelButton: true,
    confirmButtonText: "Record approval",
    confirmButtonColor: "#006633",
    inputValidator: (value) => (value.trim() ? undefined : "An approval reason is required."),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  await save(
    `/api/exams/setup/${kind}/${item.id}/approve`,
    { reason: result.value.trim(), expectedVersion: item.version },
    "Approval recorded",
  );
}
function formatDate(value: string) {
  return new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium" }).format(
    new Date(`${value}T00:00:00`),
  );
}
function formatTime(value: string) {
  return new Intl.DateTimeFormat("en-ZW", {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(new Date(value));
}

const expanded = ref("");
const details = ref<{ items: any[]; totalElements: number }>({ items: [], totalElements: 0 });
let detailRequest = 0;
watch(activeDataset, () => {
  expanded.value = "";
  ++detailRequest;
});
function loadDetailPage(page: number, size: number, parameters: Record<string, string>) {
  const resource = activeDataset.value === "sessions" ? "slots" : "availability";
  return requestRegisterPage<any>(api, "/api/exams/setup/registers/" + resource, {
    parentId: expanded.value,
    page,
    size,
    ...parameters,
  });
}
async function toggleDetails(id: string) {
  const ticket = ++detailRequest;
  expanded.value = expanded.value === id ? "" : id;
  details.value = { items: [], totalElements: 0 };
  if (!expanded.value) return;
  try {
    const page = await loadDetailPage(0, 25, {});
    if (ticket === detailRequest) details.value = page;
  } catch (error) {
    if (ticket !== detailRequest) return;
    expanded.value = "";
    await showError("Exam setup details unavailable", api.errorMessage(error));
  }
}
async function approveSession(record: ExamSessionSummary) {
  try {
    const page = await requestRegisterPage(api, "/api/exams/setup/registers/slots", {
      parentId: record.id,
      size: 1,
    });
    if (page.totalElements) await approve("sessions", record);
    else
      await showError(
        "Exam session cannot be approved yet",
        "Add at least one exam slot before approving this session.",
      );
  } catch (error) {
    await showError("Exam slots unavailable", api.errorMessage(error));
  }
}
const { bindWorkflow } = useCompactRegisterAction();
bindWorkflow(
  "exam-sessions",
  () => campus.current("sessions"),
  {
    "add-slot": openSlot,
    approve: (record) => approveSession(record),
  },
  undefined,
  () => {
    activeDataset.value = "sessions";
  },
);
bindWorkflow(
  "exam-venues",
  () => campus.current("venues"),
  {
    "add-availability": openAvailability,
  },
  undefined,
  () => {
    activeDataset.value = "venues";
  },
);
bindWorkflow(
  "module-exam-requirements",
  () => campus.current("requirements"),
  {
    approve: (record) => approve("requirements", record),
  },
  undefined,
  () => {
    activeDataset.value = "requirements";
  },
);
</script>

<template>
  <UDashboardPanel>
    <template #header
      ><UDashboardNavbar title="Exam setup"
        ><template #right
          ><UButton
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            label="Refresh"
            :loading="loading || campus.loading.value"
            @click="load" /></template></UDashboardNavbar
    ></template>
    <template #body
      ><div class="space-y-3">
        <EmhareAcademicPeriodFilter :context="academicPeriodContext" />
        <EmhareWorkspaceSummary
          title="Exam setup overview"
          :metrics="[
            { label: 'Certified venues', value: campus.count('venues') },
            { label: 'Exam capacity', value: availableCapacity },
            { label: 'Approved sessions', value: approvedSessions },
            { label: 'Approved requirements', value: approvedRequirements },
          ]"
        />

        <UAlert v-if="campus.error.value" color="error" :description="campus.error.value" />
        <div class="flex flex-wrap items-center justify-between gap-3">
          <UTabs
            v-model="activeDataset"
            :items="datasetTabs"
            value-key="value"
            :content="false"
            class="w-full min-w-0 md:flex-1"
            :ui="{
              list: 'emhare-panel grid grid-cols-2 gap-1 bg-default sm:grid-cols-4',
              indicator: 'hidden',
              trigger: 'min-h-9 data-[state=active]:bg-emhare-navy data-[state=active]:text-white',
              label: 'whitespace-normal text-center',
            }"
          />
          <UButton
            v-if="activeDataset === 'sessions'"
            label="New exam session"
            icon="i-lucide-calendar-plus"
            @click="modal = 'session'"
          />
          <EmhareGuidedActionButton
            v-else-if="activeDataset === 'venues'"
            label="New venue"
            icon="i-lucide-building-2"
            guidance-title="Exam venue setup required"
            :guidance-instructions="
              campus.count('venueTypes')
                ? []
                : ['Create an active exam venue type before creating a venue.']
            "
            @click="modal = 'venue'"
          />
          <UButton
            v-else-if="activeDataset === 'venue-types'"
            label="New venue type"
            icon="i-lucide-tags"
            @click="modal = 'venueType'"
          />
          <UButton
            v-else
            label="New Module requirement"
            icon="i-lucide-file-plus-2"
            @click="modal = 'requirement'"
          />
        </div>
        <EmhareRegisterPanel
          v-if="activeDataset === 'venue-types'"
          title="Venue types"
          framed
          :record-count="campus.count('venueTypes')"
        >
          <EmharePaginatedTable
            report="venueTypes"
            :report-filters="campusScope"
            :data="register.venueTypes"
            :load-page="campus.loadPage"
            :total-records="campus.count('venueTypes')"
            :columns="[
              { accessorKey: 'code', header: 'Code' },
              { accessorKey: 'name', header: 'Name' },
              { accessorKey: 'description', header: 'Description' },
              { accessorKey: 'status', header: 'Status' },
            ]"
            ><template #code-cell="{ row: { original: venueType } }"
              ><div class="font-mono text-xs text-primary">
                <EmhareCompactRecordLink kind="exam-venue-types" :record-id="venueType.id">
                  {{ venueType.code }}
                </EmhareCompactRecordLink>
              </div></template
            >
            <template #name-cell="{ row: { original: venueType } }"
              ><div class="font-medium">{{ venueType.name }}</div></template
            >
            <template #description-cell="{ row: { original: venueType } }"
              ><div class="text-muted">
                {{ venueType.description || "No description" }}
              </div></template
            >
            <template #status-cell="{ row: { original: venueType } }">
              <UBadge
                :label="venueType.active ? 'ACTIVE' : 'INACTIVE'"
                :color="venueType.active ? 'success' : 'neutral'"
                variant="subtle"
              />
            </template>
            <template #empty> No venue types configured. </template></EmharePaginatedTable
          >
        </EmhareRegisterPanel>
        <div v-else-if="activeDataset === 'sessions' || activeDataset === 'venues'">
          <section v-if="activeDataset === 'sessions'" class="space-y-3">
            <div class="flex items-center justify-between">
              <h2 class="text-base font-semibold">Sessions and slots</h2>
              <span class="text-xs text-muted">{{ campus.count("sessions") }} records</span>
            </div>
            <EmharePaginatedTable
              :columns="[
                { accessorKey: 'code', header: 'Exam session' },
                { accessorKey: 'status', header: 'Status' },
              ]"
              report="examSessions"
              :report-filters="campusScope"
              :data="register.sessions"
              :total-records="campus.count('sessions')"
              :load-page="campus.loadPage"
              :loading="campus.loading.value"
              ><template #code-cell="{ row: { original: session } }"
                ><UCard class="whitespace-normal" :ui="{ body: 'p-4' }"
                  ><div class="flex items-start justify-between gap-3">
                    <div>
                      <p class="text-xs font-medium text-primary">
                        <EmhareCompactRecordLink kind="exam-sessions" :record-id="session.id">
                          {{ session.academicPeriodCode }} · {{ session.code }}
                        </EmhareCompactRecordLink>
                      </p>
                      <h3 class="mt-1 font-semibold">{{ session.name }}</h3>
                      <p class="mt-1 text-sm text-muted">
                        {{ formatDate(session.startsOn) }} – {{ formatDate(session.endsOn) }} ·
                        {{ session.assessmentType.replaceAll("_", " ") }}
                      </p>
                    </div>
                    <UBadge
                      :label="session.status"
                      :color="session.status === 'APPROVED' ? 'success' : 'warning'"
                      variant="subtle"
                    />
                  </div>
                  <UButton
                    :label="expanded === session.id ? 'Hide slots' : 'View slots'"
                    variant="outline"
                    @click="toggleDetails(session.id)" />
                  <EmharePaginatedTable
                    v-if="expanded === session.id"
                    :data="details.items"
                    report="slots"
                    :report-filters="{ parentId: expanded }"
                    :load-page="loadDetailPage"
                    :total-records="details.totalElements"
                    :columns="[{ accessorKey: 'code', header: 'Slot' }]"
                  >
                    <template #code-cell="{ row: { original: slot } }"
                      ><EmhareCompactRecordLink kind="exam-session-slots" :record-id="slot.id"
                        >{{ slot.code }} · {{ formatTime(slot.startsAt) }} –
                        {{ formatTime(slot.endsAt) }}</EmhareCompactRecordLink
                      ></template
                    ></EmharePaginatedTable
                  >
                  <div v-if="session.status === 'DRAFT'" class="mt-4 flex gap-2">
                    <UButton
                      label="Add slot"
                      icon="i-lucide-clock-3"
                      color="neutral"
                      variant="outline"
                      @click="openSlot(session)"
                    /><UButton
                      label="Approve session"
                      icon="i-lucide-badge-check"
                      @click="approveSession(session)"
                    /></div></UCard></template
            ></EmharePaginatedTable>
            <UAlert
              v-if="!loading && !campus.count('sessions')"
              color="neutral"
              variant="soft"
              title="No exam sessions"
              description="Create a bounded session, add its operational slots, then record approval."
            />
          </section>
          <section v-else class="space-y-3">
            <div class="flex items-center justify-between">
              <h2 class="text-base font-semibold">Venues and availability</h2>
              <span class="text-xs text-muted">{{ campus.count("venues") }} records</span>
            </div>
            <EmharePaginatedTable
              :columns="[
                { accessorKey: 'code', header: 'Venue' },
                { accessorKey: 'examinationCapacity', header: 'Capacity' },
              ]"
              report="venues"
              :report-filters="campusScope"
              :data="register.venues"
              :total-records="campus.count('venues')"
              :load-page="campus.loadPage"
              :loading="campus.loading.value"
              ><template #code-cell="{ row: { original: venue } }"
                ><UCard class="whitespace-normal" :ui="{ body: 'p-4' }"
                  ><div class="flex items-start justify-between gap-3">
                    <div>
                      <p class="text-xs font-medium text-primary">
                        <EmhareCompactRecordLink kind="exam-venues" :record-id="venue.id">
                          {{ venue.code }} · {{ venue.venueTypeCode }}
                        </EmhareCompactRecordLink>
                      </p>
                      <h3 class="mt-1 font-semibold">{{ venue.name }}</h3>
                      <p class="mt-1 text-sm text-muted">
                        {{ venue.campusName }} · certified capacity
                        {{ venue.examinationCapacity }}
                      </p>
                    </div>
                    <UBadge
                      :label="venue.active ? 'ACTIVE' : 'INACTIVE'"
                      :color="venue.active ? 'success' : 'neutral'"
                      variant="subtle"
                    />
                  </div>
                  <UButton
                    :label="expanded === venue.id ? 'Hide availability' : 'View availability'"
                    variant="outline"
                    @click="toggleDetails(venue.id)" />
                  <EmharePaginatedTable
                    v-if="expanded === venue.id"
                    :data="details.items"
                    report="availability"
                    :report-filters="{ parentId: expanded }"
                    :load-page="loadDetailPage"
                    :total-records="details.totalElements"
                    :columns="[{ accessorKey: 'availableFrom', header: 'Availability' }]"
                  >
                    <template #availableFrom-cell="{ row: { original: slot } }"
                      ><EmhareCompactRecordLink kind="exam-venue-availability" :record-id="slot.id"
                        >{{ formatTime(slot.availableFrom) }} –
                        {{ formatTime(slot.availableUntil) }}</EmhareCompactRecordLink
                      ></template
                    ></EmharePaginatedTable
                  >
                  <UButton
                    class="mt-3"
                    label="Add availability"
                    icon="i-lucide-calendar-range"
                    size="sm"
                    color="neutral"
                    variant="outline"
                    @click="openAvailability(venue)" /></UCard></template
            ></EmharePaginatedTable>
            <UAlert
              v-if="!loading && !campus.count('venues')"
              color="neutral"
              variant="soft"
              title="No certified venues"
              description="Create a venue type, venue capacity record, and availability window."
            />
          </section>
        </div>
        <section v-else class="space-y-3">
          <h2 class="text-base font-semibold">Versioned Module exam requirements</h2>
          <EmharePaginatedTable
            :columns="[
              { accessorKey: 'moduleCode', header: 'Module requirement' },
              { accessorKey: 'status', header: 'Status' },
            ]"
            report="requirements"
            :report-filters="campusScope"
            :data="register.requirements"
            :total-records="campus.count('requirements')"
            :load-page="campus.loadPage"
            :loading="campus.loading.value"
            ><template #moduleCode-cell="{ row: { original: requirement } }"
              ><UCard class="whitespace-normal" :ui="{ body: 'p-4' }"
                ><div class="flex items-start justify-between gap-3">
                  <div>
                    <p class="text-xs font-medium text-primary">
                      <EmhareCompactRecordLink
                        kind="module-exam-requirements"
                        :record-id="requirement.id"
                      >
                        {{ requirement.moduleCode }} · version
                        {{ requirement.requirementVersion }}
                      </EmhareCompactRecordLink>
                    </p>
                    <h3 class="mt-1 font-semibold">
                      {{ requirement.moduleName }}
                    </h3>
                    <p class="mt-1 text-sm text-muted">
                      {{ requirement.durationMinutes }} min +
                      {{ requirement.readingTimeMinutes }} min reading ·
                      {{ requirement.requiredVenueTypeCode || "Any certified venue" }}
                    </p>
                  </div>
                  <UBadge
                    :label="requirement.status"
                    :color="
                      requirement.status === 'APPROVED'
                        ? 'success'
                        : requirement.status === 'DRAFT'
                          ? 'warning'
                          : 'neutral'
                    "
                    variant="subtle"
                  />
                </div>
                <UButton
                  v-if="requirement.status === 'DRAFT'"
                  class="mt-4"
                  label="Approve requirement"
                  icon="i-lucide-badge-check"
                  @click="approve('requirements', requirement)" /></UCard></template
          ></EmharePaginatedTable>
        </section></div
    ></template>
  </UDashboardPanel>

  <EmhareRecordDrawer
    :open="modal === 'venueType'"
    title="Create venue type"
    @update:open="
      (value) => {
        if (!value) modal = null;
      }
    "
    ><template #body
      ><div class="space-y-4">
        <UFormField label="Code" required
          ><UInput v-model="venueTypeForm.code" class="w-full" /></UFormField
        ><UFormField label="Name" required
          ><UInput v-model="venueTypeForm.name" class="w-full" /></UFormField
        ><UFormField label="Description"
          ><UTextarea v-model="venueTypeForm.description" class="w-full"
        /></UFormField></div></template
    ><template #footer
      ><UButton label="Create venue type" :loading="saving" @click="createVenueType" /></template
  ></EmhareRecordDrawer>
  <EmhareRecordDrawer
    :open="modal === 'venue'"
    presentation="page"
    title="Create certified exam venue"
    @update:open="
      (value) => {
        if (!value) modal = null;
      }
    "
    ><template #body
      ><div class="grid gap-4 sm:grid-cols-2">
        <UFormField label="Venue type" required
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Venue type"
            v-model="venueForm.venueTypeId"
            resource="/api/exams/setup/lookups/venueTypes"
            class="w-full" /></UFormField
        ><UFormField label="Code" required
          ><UInput v-model="venueForm.code" class="w-full" /></UFormField
        ><UFormField label="Name" required
          ><UInput v-model="venueForm.name" class="w-full" /></UFormField
        ><UFormField label="Campus" required
          ><UInput v-model="venueForm.campusName" class="w-full" /></UFormField
        ><UFormField label="Building"><UInput v-model="venueForm.buildingName" /></UFormField
        ><UFormField label="Room"><UInput v-model="venueForm.roomName" /></UFormField
        ><UFormField label="Certified exam capacity" required
          ><UInput
            v-model.number="venueForm.examinationCapacity"
            type="number"
            min="1" /></UFormField
        ><UFormField label="Accessibility notes"
          ><UInput v-model="venueForm.accessibilityNotes"
        /></UFormField></div></template
    ><template #footer
      ><UButton label="Create venue" :loading="saving" @click="createVenue" /></template
  ></EmhareRecordDrawer>
  <EmhareRecordDrawer
    :open="modal === 'session'"
    title="Create exam session"
    @update:open="
      (value) => {
        if (!value) modal = null;
      }
    "
    ><template #body
      ><div class="space-y-4">
        <UFormField label="Open academic period" required
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Open academic period"
            v-model="sessionForm.academicPeriodId"
            resource="academicPeriods"
            :params="{ status: 'OPEN', id: academicPeriodContext.selectedAcademicPeriodId.value }"
            class="w-full"
        /></UFormField>
        <div class="grid gap-4 sm:grid-cols-2">
          <UFormField label="Code" required><UInput v-model="sessionForm.code" /></UFormField
          ><UFormField label="Name" required><UInput v-model="sessionForm.name" /></UFormField
          ><UFormField label="Assessment type"
            ><USelect
              v-model="sessionForm.assessmentType"
              :items="['FINAL_EXAM', 'SUPPLEMENTARY', 'DEFERRED', 'SPECIAL']" /></UFormField
          ><span /><UFormField label="Starts on"
            ><UInput v-model="sessionForm.startsOn" type="date" /></UFormField
          ><UFormField label="Ends on"
            ><UInput v-model="sessionForm.endsOn" type="date"
          /></UFormField>
        </div></div></template
    ><template #footer
      ><UButton label="Create draft session" :loading="saving" @click="createSession" /></template
  ></EmhareRecordDrawer>
  <EmhareRecordDrawer
    :open="modal === 'slot'"
    title="Add session slot"
    @update:open="
      (value) => {
        if (!value) modal = null;
      }
    "
    ><template #body
      ><div class="space-y-4">
        <UFormField label="Slot code" required><UInput v-model="slotForm.code" /></UFormField
        ><UFormField label="Starts at" required
          ><UInput v-model="slotForm.startsAt" type="datetime-local" /></UFormField
        ><UFormField label="Ends at" required
          ><UInput v-model="slotForm.endsAt" type="datetime-local"
        /></UFormField></div></template
    ><template #footer><UButton label="Add slot" :loading="saving" @click="addSlot" /></template
  ></EmhareRecordDrawer>
  <EmhareRecordDrawer
    :open="modal === 'availability'"
    title="Add venue availability"
    @update:open="
      (value) => {
        if (!value) modal = null;
      }
    "
    ><template #body
      ><div class="space-y-4">
        <UFormField label="Available from" required
          ><UInput v-model="availabilityForm.availableFrom" type="datetime-local" /></UFormField
        ><UFormField label="Available until" required
          ><UInput v-model="availabilityForm.availableUntil" type="datetime-local" /></UFormField
        ><UFormField label="Notes"
          ><UTextarea v-model="availabilityForm.notes"
        /></UFormField></div></template
    ><template #footer
      ><UButton label="Add availability" :loading="saving" @click="addAvailability" /></template
  ></EmhareRecordDrawer>
  <EmhareRecordDrawer
    :open="modal === 'requirement'"
    title="Create Module exam requirement"
    @update:open="
      (value) => {
        if (!value) modal = null;
      }
    "
    ><template #body
      ><div class="space-y-4">
        <UFormField label="Academic period" required
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Academic period"
            v-model="requirementForm.academicPeriodId"
            resource="academicPeriods"
            :params="{ status: 'OPEN', id: academicPeriodContext.selectedAcademicPeriodId.value }"
            class="w-full" /></UFormField
        ><UFormField label="Module" required
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Module"
            v-model="requirementForm.moduleId"
            resource="modules"
            :params="{ status: 'ACTIVE' }"
            class="w-full"
        /></UFormField>
        <div class="grid gap-4 sm:grid-cols-2">
          <UFormField label="Writing minutes"
            ><UInput
              v-model.number="requirementForm.durationMinutes"
              type="number"
              min="15"
              max="480" /></UFormField
          ><UFormField label="Reading minutes"
            ><UInput
              v-model.number="requirementForm.readingTimeMinutes"
              type="number"
              min="0"
              max="120"
          /></UFormField>
        </div>
        <UFormField label="Required venue type"
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Required venue type"
            v-model="requirementForm.requiredVenueTypeId"
            resource="/api/exams/setup/lookups/venueTypes"
            class="w-full" /></UFormField
        ><UFormField label="Special requirements"
          ><UTextarea v-model="requirementForm.specialRequirements"
        /></UFormField></div></template
    ><template #footer
      ><UButton
        label="Create draft requirement"
        :loading="saving"
        @click="createRequirement" /></template
  ></EmhareRecordDrawer>
</template>
