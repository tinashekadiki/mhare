<script setup lang="ts">
// Author: Tinashe K
import { computed, ref, watch } from "vue";
import { registerRecordsById } from "../../../utils/register-page";
type Permission = {
  permissionName: string;
  roleName: string;
  groupPath?: string;
  scopeType: string;
  scopeId?: string;
};
type Inspection = { grants: Permission[]; conflicts: { message: string }[] };
const props = defineProps<{ userId: string }>();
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
      access.value = result;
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
const columns = [
  { accessorKey: "permissionName", header: "Permission", enableHiding: false },
  { accessorKey: "roleName", header: "Granted through", enableHiding: false },
  { accessorKey: "scope", header: "Scope", enableHiding: false },
];
const queryFields = { roleName: ["roleName", "groupPath"], scope };
const filtered = computed(() => {
  const term = search.value.trim().toLowerCase();
  return access.value!.grants.filter((g) =>
    [g.permissionName, g.roleName, g.groupPath, scope(g)].join(" ").toLowerCase().includes(term),
  );
});
</script>
<template>
  <section aria-label="Effective access" class="space-y-3">
    <div v-if="failed" role="alert" class="flex items-center gap-3 text-sm">
      Could not verify access for this user.<UButton
        label="Retry"
        variant="outline"
        @click="retry++"
      />
    </div>
    <p v-else-if="!access" role="status" class="text-sm text-muted">Checking permissions…</p>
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
        v-if="filtered.length"
        :key="userId"
        :columns="columns"
        :data="filtered"
        :query-fields="queryFields"
        class="rounded-lg border border-muted"
      >
        <template #roleName-cell="{ row }">
          {{ row.original.roleName }}
          <div v-if="row.original.groupPath" class="break-all text-xs text-muted">
            Group · {{ row.original.groupPath }}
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
</template>
