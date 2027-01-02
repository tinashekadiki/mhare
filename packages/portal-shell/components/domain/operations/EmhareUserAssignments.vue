<script setup lang="ts">
// Author: Tinashe K
import { computed, nextTick, ref, watch } from "vue";
import EmhareInfoTip from "../../actions/EmhareInfoTip.vue";
import EmhareRemoteSelect from "../../forms/EmhareRemoteSelect.vue";
import { registerRecordsById, requestRegisterPage } from "../../../utils/register-page";
import {
  defaultBindings,
  missingUnit,
  sameBindings,
  publishedRoleLabel,
  type PublishedRoleVersion,
  type UserRoleChanges,
} from "../../../utils/role-assignment";

type Assignment = {
  id: string;
  roleBundleId: string;
  roleCode: string;
  roleName: string;
  roleVersionId?: string;
  scopeBindings: Record<string, string>;
  status: string;
  startsAt: string;
  endsAt?: string;
  pendingAction?: string;
  originalOnly?: boolean;
};
type Row = {
  key: string;
  original?: Assignment;
  mode: "view" | "edit" | "remove";
  roleId: string;
  bindings: Record<string, string>;
  end: string;
  version?: PublishedRoleVersion;
  loading?: boolean;
  error?: string;
  revision: number;
};
const props = defineProps<{ userId: string; showEmpty: boolean }>();
const emit = defineEmits<{ change: [state: UserRoleChanges] }>();
const api = useEmhareApi();
const { confirmAction } = useEmhareConfirm();
const rows = ref<Row[]>([]);
const units = ref<Record<string, string>>({});
const loading = ref(false);
const failed = ref(false);
const page = ref(0);
const total = ref(0);
const pageSize = 25;
let sequence = 0;
let generation = 0;
function rowFor(original?: Assignment): Row {
  return {
    key: original?.originalOnly ? "original-" + original.id : (original?.id ?? "new-" + ++sequence),
    original,
    mode: original ? "view" : "edit",
    roleId: original?.roleBundleId ?? "",
    bindings: { ...original?.scopeBindings },
    end: localDate(original?.endsAt),
    revision: 0,
  };
}
const panel = ref<HTMLElement>();
async function addRole() {
  rows.value.push(rowFor());
  await nextTick();
  const row = panel.value?.querySelector<HTMLElement>(".assignment-row:last-child");
  row?.scrollIntoView({ block: "nearest" });
  row?.querySelector<HTMLElement>('[aria-label="Role"]')?.focus({ preventScroll: true });
}
function localDate(value?: string) {
  if (!value) return "";
  const date = new Date(value);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
}
async function load(index: number) {
  const token = ++generation;
  loading.value = true;
  failed.value = false;
  try {
    const result = await requestRegisterPage<Assignment>(
      api,
      "/api/core/registers/directAssignments",
      { userId: props.userId, page: index, size: pageSize },
    );
    const ids = result.items
      .flatMap((row) => Object.values(row.scopeBindings))
      .filter((value) => value !== "SELF" && value !== "INSTITUTION");
    const names = await registerRecordsById<{ id: string; name: string }>(
      api,
      "academicUnits",
      ids,
    ).catch(() => []);
    if (token !== generation) return;
    units.value = Object.fromEntries(names.map((unit) => [unit.id, unit.name]));
    rows.value = result.items.map(rowFor);
    total.value = result.totalElements;
    page.value = index;
  } catch {
    if (token === generation) failed.value = true;
  } finally {
    if (token === generation) loading.value = false;
  }
}
watch(
  () => props.userId,
  () => {
    rows.value = [];
    void load(0);
  },
  { immediate: true },
);
function scopeLabel(value: string) {
  if (value === "SELF") return "Own records";
  if (value === "INSTITUTION") return "Institution-wide";
  return units.value[value] ?? "Academic unit unavailable";
}
async function edit(row: Row, roleId: string) {
  const revision = ++row.revision;
  row.mode = "edit";
  row.roleId = roleId;
  row.version = undefined;
  row.bindings = {};
  row.error = "";
  row.loading = !!roleId;
  if (!roleId) return;
  try {
    const result = await requestRegisterPage<PublishedRoleVersion>(
      api,
      "/api/core/registers/governedRoleVersions",
      { roleId, size: 1, published: true, detail: true, ids: row.original?.roleVersionId },
    );
    if (revision !== row.revision) return;
    row.version = result.items[0];
    if (!row.version?.grants.length) {
      row.error = "Choose a published role with permissions.";
      return;
    }
    row.bindings = { ...defaultBindings(row.version.scopeSlots), ...row.original?.scopeBindings };
  } catch {
    if (revision === row.revision) row.error = "Could not load this role.";
  } finally {
    if (revision === row.revision) row.loading = false;
  }
}
function undo(row: Row) {
  const index = rows.value.indexOf(row);
  rows.value.splice(index, 1, ...(row.original ? [rowFor(row.original)] : []));
}
function issue(row: Row) {
  if (row.error) return row.error;
  if (!row.version || missingUnit(row.version.scopeSlots, row.bindings)) return "Incomplete";
  if (row.end && new Date(row.end).getTime() <= Date.now()) return "Choose a future end date.";
  if (
    rows.value.some(
      (other) =>
        other !== row &&
        other.roleId === row.roleId &&
        sameBindings(other.bindings, row.bindings) &&
        (other.mode === "edit" || ["ACTIVE", "PENDING_APPROVAL"].includes(other.original!.status)),
    )
  )
    return "This role and scope are already selected.";
  return "";
}
const changed = computed(() => rows.value.filter((row) => row.mode !== "view"));
const draft = computed<UserRoleChanges>(() => {
  const edits = changed.value.filter((row) => row.mode === "edit");
  const removals = changed.value.filter((row) => row.mode === "remove").map((row) => row.original!);
  return {
    invalid: edits.some((row) => !!issue(row)),
    removals: removals.filter((item) => !item.originalOnly).map((item) => item.id),
    originalRemovals: removals.filter((item) => item.originalOnly).map((item) => item.id),
    selections: edits
      .filter(
        (row) =>
          !row.original ||
          !sameBindings(row.bindings, row.original.scopeBindings) ||
          row.end !== localDate(row.original.endsAt),
      )
      .map((row) => ({
        assignmentId: row.original?.id,
        roleBundleId: row.roleId,
        scopeBindings: { ...row.bindings },
        endsAt:
          row.original && row.end === localDate(row.original.endsAt)
            ? (row.original.endsAt ?? null)
            : row.end
              ? new Date(row.end).toISOString()
              : null,
      })),
  };
});
watch(draft, (state) => emit("change", state), { immediate: true });
type Preview = {
  conflicts: { message: string }[];
  grants: { capabilityCode: string; assignmentId?: string }[];
};
const preview = ref<Preview>();
const previewFailed = ref(false);
const previewRow = ref("");
let revision = 0;
watch(
  draft,
  () => {
    revision++;
    preview.value = undefined;
    previewRow.value = "";
    previewFailed.value = false;
  },
  { flush: "sync" },
);
async function previewAddition(row: Row) {
  const ticket = ++revision;
  preview.value = undefined;
  previewRow.value = row.key;
  previewFailed.value = false;
  try {
    const result = await api.request<Preview>(
      "/api/core/authorization/effective-access/simulations",
      {
        method: "POST",
        body: {
          userId: props.userId,
          roleBundleId: row.roleId,
          scopeBindings: { ...row.bindings },
        },
      },
    );
    if (ticket === revision) preview.value = result;
  } catch {
    if (ticket === revision) previewFailed.value = true;
  }
}
function status(row: Row) {
  if (row.mode === "remove") return "To remove";
  if (row.mode === "edit") return "Unsaved";
  const item = row.original!;
  if (item.status === "PENDING_APPROVAL") return "Pending approval";
  if (item.status === "ACTIVE") {
    if (Date.parse(item.startsAt) > Date.now()) return "Scheduled";
    if (item.endsAt && Date.parse(item.endsAt) <= Date.now()) return "Expired";
    return "Active";
  }
  return item.status === "REVOKED" ? "Revoked" : "Rejected";
}
function canRemove(row: Row) {
  return (
    row.mode === "view" &&
    !row.original?.pendingAction &&
    ["Active", "Scheduled"].includes(status(row))
  );
}
const removableRows = computed(() => rows.value.filter(canRemove));
async function removeAll() {
  const targets = removableRows.value;
  if (
    await confirmAction({
      title: "Mark direct assignments for removal?",
      text: `Mark ${targets.length} assignments on this page. Save changes to submit them for approval.`,
      confirmButtonText: "Mark for removal",
      destructive: true,
    })
  ) {
    for (const row of targets) row.mode = "remove";
  }
}
</script>
<template>
  <section
    ref="panel"
    class="emhare-panel assignment-panel min-w-0"
    aria-label="Direct assignments"
  >
    <div class="flex flex-wrap items-center gap-3 p-4">
      <span class="emhare-icon-tile size-9"
        ><UIcon name="i-lucide-shield-check" class="size-5"
      /></span>
      <div class="min-w-0 flex-1 basis-56">
        <h2 class="text-base font-semibold text-emhare-ink">Direct assignments</h2>
        <p v-if="changed.length" class="text-sm text-muted">
          Save changes to submit role updates for approval.
        </p>
      </div>
      <UButton
        v-if="!loading && !failed && !changed.length && removableRows.length > 1"
        :label="total > pageSize ? 'Remove all on page' : 'Remove all'"
        color="error"
        variant="ghost"
        @click="removeAll"
      />
      <UButton
        icon="i-lucide-plus"
        label="Add Roles"
        variant="outline"
        :disabled="loading || failed || rows.length >= 100"
        color="primary"
        @click="addRole"
      />
    </div>
    <div v-if="failed" class="p-4 text-error" role="alert">
      Could not load assignments. <UButton label="Retry" variant="link" @click="load(page)" />
    </div>
    <p v-else-if="loading" class="p-4 text-muted" role="status">Loading assignments…</p>
    <p v-else-if="!rows.length && showEmpty" class="border-t border-muted p-4 text-sm text-muted">
      No direct assignments or active permissions.
    </p>
    <div v-else-if="rows.length" role="table" aria-label="Assignments" class="text-sm">
      <div
        role="row"
        class="assignment-row headings bg-elevated/60 text-xs font-semibold text-muted"
      >
        <span role="columnheader">Role</span><span role="columnheader">Access scope</span
        ><span role="columnheader">Status</span><span role="columnheader">Actions</span>
      </div>
      <div
        v-for="row in rows"
        :key="row.key"
        role="row"
        class="assignment-row"
        :class="{ draft: row.mode === 'edit', 'bg-error/5': row.mode === 'remove' }"
      >
        <div role="cell">
          <template v-if="row.original"
            ><div class="font-semibold text-highlighted">{{ row.original.roleName }}</div>
            <div class="mt-0.5 font-mono text-xs text-muted">
              {{ row.original.roleCode }}
            </div></template
          >
          <EmhareRemoteSelect
            close-on-select
            v-else
            class="min-w-0 w-full max-w-full"
            aria-label="Role"
            resource="governedRoles"
            placeholder="Select role"
            :format-label="publishedRoleLabel"
            :model-value="row.roleId"
            @update:model-value="edit(row, $event)"
          />
          <template v-if="row.mode === 'edit'">
            <label v-if="row.original" class="mt-2 block text-xs text-muted"
              >Ends at (optional)<input
                v-model="row.end"
                type="datetime-local"
                class="mt-1 block w-full min-w-0 rounded-md border border-default bg-default p-1.5 text-default"
            /></label>
            <p
              v-if="issue(row) && issue(row) !== 'Incomplete'"
              role="alert"
              class="mt-1 text-xs text-error"
            >
              {{ issue(row) }}
            </p>
            <UButton v-if="row.error" label="Retry" variant="link" @click="edit(row, row.roleId)" />
          </template>
        </div>
        <div role="cell" class="space-y-1.5">
          <template v-if="row.mode === 'edit'">
            <p v-if="row.loading" class="text-muted">Loading scope…</p>
            <p v-else-if="!row.version" class="text-muted">Select a role first</p>
            <div v-for="slot in row.version?.scopeSlots" :key="slot.slotKey">
              <template v-if="slot.scopeType === 'ACADEMIC_UNIT'">
                <p v-if="row.version!.scopeSlots.length > 1" class="mb-1 text-xs text-muted">
                  {{ slot.description || slot.slotKey }}
                </p>
                <EmhareRemoteSelect
                  close-on-select
                  class="min-w-0 w-full max-w-full"
                  resource="academicUnits"
                  :aria-label="slot.description || slot.slotKey"
                  :aria-required="slot.required"
                  :params="{ status: 'ACTIVE' }"
                  placeholder="Select academic unit"
                  :model-value="row.bindings[slot.slotKey]"
                  @update:model-value="
                    $event
                      ? (row.bindings[slot.slotKey] = $event)
                      : delete row.bindings[slot.slotKey]
                  "
                />
              </template>
              <span v-else>{{ scopeLabel(slot.scopeType) }}</span>
            </div>
          </template>
          <template v-else>
            <div v-for="(value, key) in row.bindings" :key="key" class="flex items-center gap-2">
              <UIcon
                :name="value === 'INSTITUTION' ? 'i-lucide-landmark' : 'i-lucide-building-2'"
                class="size-4 shrink-0 text-muted"
              />
              <span
                ><span
                  v-if="Object.keys(row.bindings).length > 1"
                  class="block text-xs text-muted"
                  >{{ key }}</span
                >{{ scopeLabel(value) }}</span
              >
            </div>
            <p v-if="row.original?.endsAt" class="text-xs text-muted">
              Ends {{ new Date(row.original.endsAt).toLocaleString() }}
            </p>
          </template>
        </div>
        <div role="cell">
          <span
            class="inline-block rounded-md px-2 py-1 text-xs font-medium"
            :class="
              status(row) === 'Active'
                ? 'bg-success/10 text-success'
                : row.mode === 'remove'
                  ? 'bg-error/10 text-error'
                  : row.mode === 'edit'
                    ? 'bg-uzorange-100 text-uzorange-900'
                    : 'bg-elevated text-default'
            "
            >{{ status(row) }}</span
          >
        </div>
        <div role="cell" class="flex flex-wrap items-center gap-1">
          <div
            v-if="
              row.original?.pendingAction === 'REVOKE_ASSIGNMENT' ||
              row.original?.pendingAction === 'EDIT_ASSIGNMENT'
            "
            class="flex items-center gap-1 text-xs text-muted"
          >
            <span
              >{{
                row.original.pendingAction === "REVOKE_ASSIGNMENT" ? "Removal" : "Edit"
              }}
              awaiting approval</span
            >
            <EmhareInfoTip
              label="About role approval"
              text="Saving submits a request. A reviewer must approve the change in Roles &amp; Permissions → Approvals."
            />
          </div>
          <UButton
            v-if="row.mode === 'edit' && !row.original && !issue(row)"
            label="Preview"
            variant="ghost"
            size="sm"
            @click="previewAddition(row)"
          />
          <UButton
            v-if="row.mode !== 'view'"
            :label="row.original ? 'Undo' : 'Discard'"
            :icon="row.original ? 'i-lucide-undo-2' : 'i-lucide-x'"
            color="neutral"
            variant="ghost"
            size="sm"
            @click="undo(row)"
          />
          <template v-else-if="canRemove(row)">
            <UButton
              v-if="!row.original?.originalOnly && status(row) === 'Active'"
              label="Edit"
              icon="i-lucide-pencil"
              variant="ghost"
              size="sm"
              @click="edit(row, row.roleId)"
            />
            <UButton
              label="Remove"
              icon="i-lucide-trash-2"
              color="error"
              variant="ghost"
              size="sm"
              @click="row.mode = 'remove'"
            />
          </template>
        </div>
        <div v-if="previewRow === row.key" class="col-span-full text-sm" role="status">
          <p v-if="previewFailed" class="text-error">Preview unavailable. Try again.</p>
          <template v-else-if="preview">
            <p v-for="conflict in preview.conflicts" :key="conflict.message" class="text-warning">
              {{ conflict.message }}
            </p>
            <strong>Permissions from this role</strong>
            <ul class="mt-1 list-inside list-disc sm:columns-2">
              <li
                v-for="grant in row.version?.grants"
                :key="grant.capabilityCode + grant.scopeSlotKey"
              >
                {{ grant.capabilityName || grant.capabilityCode }}
              </li>
            </ul>
          </template>
          <p v-else>Checking permissions…</p>
        </div>
      </div>
    </div>
    <div
      v-if="total > pageSize"
      class="flex flex-wrap items-center justify-end gap-3 border-t border-muted p-3 text-sm"
    >
      <span v-if="changed.length">Save or undo changes before switching pages.</span>
      <UButton
        label="Previous"
        variant="outline"
        :disabled="loading || page === 0 || !!changed.length"
        @click="load(page - 1)"
      />
      Page {{ page + 1 }} of {{ Math.ceil(total / pageSize) }}
      <UButton
        label="Next"
        variant="outline"
        :disabled="loading || (page + 1) * pageSize >= total || !!changed.length"
        @click="load(page + 1)"
      />
    </div>
  </section>
</template>
<style scoped>
.assignment-panel {
  container-type: inline-size;
  overflow: hidden;
}
.assignment-row {
  display: grid;
  grid-template-columns: minmax(0, 1.15fr) minmax(0, 1fr) minmax(100px, 0.55fr) 174px;
  gap: 1rem;
  align-items: center;
  padding: 0.95rem 1.15rem;
  border-top: 1px solid var(--color-emhare-border);
}
.assignment-row > div {
  min-width: 0;
  overflow-wrap: anywhere;
}
.headings {
  padding-block: 0.65rem;
}
.draft {
  background: #f6f9ff;
  box-shadow: inset 3px 0 var(--color-uzazure-500);
}
@container (width < 770px) {
  .headings {
    display: none;
  }
  .assignment-row:not(.headings) {
    grid-template-columns: minmax(0, 1fr);
    gap: 0.6rem;
  }
  .assignment-row > div:last-child:empty {
    display: none;
  }
}
</style>
