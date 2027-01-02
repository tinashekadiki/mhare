<script setup lang="ts">
// Author: Tinashe K
import { computed, ref, watch } from "vue";
import EmhareTableReport from "../../reports/EmhareTableReport.vue";
import { registerRecordsById } from "../../../utils/register-page";
type Permission = {
  permissionName: string;
  roleName: string;
  groupPath?: string | null;
  scopeType: string;
  scopeId?: string;
};
type Inspection = { grants: Permission[]; conflicts: { message: string }[] };
const props = withDefaults(defineProps<{ userId: string; panel?: string }>(), {
  panel: "effective",
});
const api = useEmhareApi();
const access = ref<Inspection>();
const units = ref<Record<string, string>>({});
const retry = ref(0);
const failed = ref(false);
const search = ref("");
watch(
  [() => props.userId, retry],
  async ([id], _, cleanup) => {
    let stale = false;
    cleanup(() => {
      stale = true;
    });
    access.value = undefined;
    search.value = "";
    failed.value = false;
    try {
      const result = await api.request<Inspection>("/api/core/users/" + id + "/effective-access");
      if (stale) return;
      const ids = result.grants
        .filter((g) => g.scopeType === "ACADEMIC_UNIT")
        .map((g) => g.scopeId);
      const labels = await registerRecordsById<{ id: string; name: string }>(
        api,
        "academicUnits",
        ids,
      ).catch(() => []);
      if (stale) return;
      units.value = Object.fromEntries(labels.map((unit) => [unit.id, unit.name]));
      access.value = { ...result, grants: distinctGrants(result.grants, true) };
    } catch {
      if (!stale) failed.value = true;
    }
  },
  { immediate: true },
);
function scope(grant: Permission) {
  if (grant.scopeType === "INSTITUTION") return "Institution-wide";
  if (grant.scopeType === "SELF") return "Own records";
  return grant.scopeId && (units.value[grant.scopeId] || grant.scopeId);
}
function sourceLabel(grant: Permission) {
  return grant.groupPath ? "Group · " + grant.groupPath : "Direct";
}
function distinctGrants(grants: Permission[], includePermission: boolean) {
  const unique = new Map<string, Permission>();
  for (const grant of grants) {
    const key = JSON.stringify([
      grant.roleName,
      grant.groupPath,
      grant.scopeType,
      grant.scopeId,
      includePermission ? grant.permissionName : null,
    ]);
    unique.set(key, grant);
  }
  return [...unique.values()];
}
const activeRoles = computed(() => distinctGrants(access.value!.grants, false));
const groupRoles = computed(() => activeRoles.value.filter((role) => role.groupPath));
const roleColumns = [
  { accessorKey: "roleName", header: "Role", enableHiding: false },
  { accessorKey: "source", header: "Source", enableHiding: false },
  { accessorKey: "scope", header: "Scope", enableHiding: false },
];
const columns = [
  { accessorKey: "permissionName", header: "Permission", enableHiding: false },
  { accessorKey: "roleName", header: "Granted through", enableHiding: false },
  { accessorKey: "scope", header: "Scope", enableHiding: false },
];
const queryFields = {
  roleName: (grant: Permission) => [grant.roleName, sourceLabel(grant)].join(" "),
  source: sourceLabel,
  scope,
};
const filtered = computed(() => {
  const term = search.value.trim().toLowerCase();
  return access.value!.grants.filter((g) =>
    [g.permissionName, g.roleName, sourceLabel(g), scope(g)].join(" ").toLowerCase().includes(term),
  );
});
</script>
<template>
  <section
    v-if="panel !== 'audit'"
    :aria-label="panel === 'roles' ? 'Active roles' : 'Effective access'"
    class="space-y-3"
  >
    <div v-if="failed" role="alert" class="flex items-center gap-3 text-sm">
      Could not verify access for this user.<UButton
        label="Retry"
        variant="outline"
        @click="retry++"
      />
    </div>
    <p v-else-if="!access" role="status" class="text-sm text-muted">Checking permissions…</p>
    <template v-else-if="panel === 'roles'">
      <EmhareTableReport
        v-if="activeRoles.length"
        resource="activeRoles"
        :criteria="{ recordId: userId }"
        :total="activeRoles.length"
      />
      <template v-if="$slots.assignments ? groupRoles.length : activeRoles.length">
        <h2 class="text-base font-semibold text-emhare-ink">
          {{ $slots.assignments ? "Group roles" : "Active roles" }}
        </h2>
        <EmharePaginatedTable
          :columns="roleColumns"
          :data="$slots.assignments ? groupRoles : activeRoles"
          :query-fields="queryFields"
          class="rounded-lg border border-muted"
        >
          <template #source-cell="{ row }">{{ sourceLabel(row.original) }}</template>
          <template #scope-cell="{ row }">{{ scope(row.original) }}</template>
        </EmharePaginatedTable>
      </template>
    </template>
    <template v-else>
      <UAlert
        v-for="conflict in access.conflicts"
        :key="conflict.message"
        color="warning"
        :title="conflict.message"
      />
      <UInput
        v-model="search"
        type="search"
        icon="i-lucide-search"
        placeholder="Search permissions"
        aria-label="Search permissions"
        class="w-full sm:w-80"
      />
      <EmharePaginatedTable
        report="effectiveAccess"
        :report-filters="{ recordId: props.userId, search }"
        v-if="filtered.length"
        :key="userId"
        :columns="columns"
        :data="filtered"
        :query-fields="queryFields"
        class="rounded-lg border border-muted"
      >
        <template #roleName-cell="{ row }">
          {{ row.original.roleName }}
          <div class="break-all text-xs text-muted">
            {{ sourceLabel(row.original) }}
          </div>
        </template>
        <template #scope-cell="{ row }">{{ scope(row.original) }}</template>
        <template #empty>No matching permissions.</template>
      </EmharePaginatedTable>
      <p v-else class="py-4 text-center text-sm text-muted">
        {{ search.trim() ? "No matching permissions." : "No active permissions." }}
      </p>
    </template>
  </section>
  <div v-show="panel === 'roles'">
    <slot name="assignments" :show-empty="access?.grants.length === 0" />
  </div>
</template>
