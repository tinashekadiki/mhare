<!-- Author: Tinashe K -->
<script setup lang="ts">
import EmhareInfoTip from "../../actions/EmhareInfoTip.vue";
import type { OperationalDashboardSnapshot } from "../../../utils/operational-dashboard";

const props = defineProps<{
  snapshot: OperationalDashboardSnapshot;
}>();

const maximumDistributionValue = computed(() =>
  Math.max(1, ...props.snapshot.distribution.map((item) => item.value)),
);
</script>

<template>
  <div
    v-if="snapshot.key === 'finance'"
    class="grid items-start gap-4 xl:grid-cols-[minmax(0,3fr)_minmax(16rem,2fr)]"
  >
    <section class="min-w-0 space-y-2">
      <h2 class="font-semibold">Work queues</h2>
      <EmharePaginatedTable
        report="financeQueues"
        aria-label="Finance work queues"
        :columns="[
          { accessorKey: 'label', header: 'Queue' },
          { accessorKey: 'value', header: 'Pending' },
          { id: 'actions', header: 'Actions' },
        ]"
        :data="snapshot.actions"
      >
        <template #label-cell="{ row: { original: task } }"
          ><span class="font-medium">{{ task.label }}</span>
          <EmhareInfoTip :label="'About ' + task.label" :text="task.description" />
        </template>
        <template #value-cell="{ row: { original: task } }"
          ><span class="tabular-nums">{{ task.value }}</span></template
        >
        <template #actions-cell="{ row: { original: task } }"
          ><UButton
            icon="i-lucide-arrow-up-right"
            variant="ghost"
            :aria-label="'Open queue for ' + task.label"
            :to="task.to"
        /></template>
      </EmharePaginatedTable>
    </section>
    <section class="space-y-2">
      <h2 class="font-semibold">Payment status</h2>
      <dl class="divide-y divide-default rounded-lg border border-default bg-default">
        <div
          class="flex items-center justify-between px-4 py-3 text-sm"
          v-for="item in snapshot.distribution"
          :key="item.label"
        >
          <dt>{{ item.label }}</dt>
          <dd class="font-semibold tabular-nums">{{ item.value }}</dd>
        </div>
        <div v-if="!snapshot.distribution.length" class="p-4 text-muted">No payments recorded</div>
      </dl>
      <details class="rounded-lg border border-default bg-default p-4 text-sm">
        <summary class="cursor-pointer font-medium">Finance totals</summary>
        <dl class="mt-3 space-y-2">
          <div v-for="metric in snapshot.metrics" :key="metric.label" class="flex justify-between">
            <dt>{{ metric.label }}</dt>
            <dd class="font-semibold tabular-nums">{{ metric.value }}</dd>
          </div>
        </dl>
      </details>
    </section>
    <nav aria-label="Finance workspaces" class="flex flex-wrap gap-2 xl:col-span-2">
      <UButton
        v-for="workspace in snapshot.links"
        :key="workspace.to"
        :label="workspace.label"
        :to="workspace.to"
        :icon="workspace.icon"
        variant="outline"
        color="neutral"
      />
    </nav>
  </div>
  <div v-else class="space-y-4">
    <section aria-labelledby="module-snapshot-heading" class="space-y-3">
      <div
        class="flex flex-wrap items-center justify-between gap-x-6 gap-y-2 emhare-page-banner px-4 py-3"
      >
        <h2 id="module-snapshot-heading" class="text-lg font-semibold">Module snapshot</h2>
        <p class="max-w-2xl text-sm leading-5 text-blue-100">{{ snapshot.scopeNote }}</p>
      </div>
      <div class="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <EmhareKpiCard
          v-for="metric in snapshot.metrics"
          :key="metric.label"
          :label="metric.label"
          :value="metric.value"
          :hint="metric.hint"
          :icon="metric.icon"
          :tone="metric.tone"
        />
      </div>
    </section>

    <section aria-labelledby="module-workload-heading" class="emhare-panel">
      <h2 id="module-workload-heading" class="px-4 py-3 text-base font-semibold text-emhare-ink">
        Operational workload
      </h2>
      <ul class="divide-y divide-default border-t border-emhare-border">
        <li
          v-for="action in snapshot.actions"
          :key="`${action.label}-${action.to}`"
          class="emhare-workload-row"
        >
          <span class="emhare-icon-tile size-9">
            <UIcon :name="action.icon" class="size-4" />
          </span>
          <div class="min-w-36 flex-1">
            <p class="text-sm font-semibold text-emhare-ink">{{ action.label }}</p>
            <p class="text-xs leading-5 text-muted">{{ action.description }}</p>
          </div>
          <span class="min-w-8 text-end text-lg font-semibold tabular-nums text-emhare-ink">
            {{ action.value }}
          </span>
          <UButton
            :to="action.to"
            :aria-label="`Open queue for ${action.label}`"
            label="Open queue"
            trailing-icon="i-lucide-arrow-up-right"
            color="primary"
            variant="ghost"
          />
        </li>
      </ul>
    </section>

    <div class="grid gap-4 xl:grid-cols-[minmax(0,1.05fr)_minmax(0,.95fr)]">
      <section aria-labelledby="module-distribution-heading" class="emhare-panel p-4">
        <div class="flex items-start justify-between gap-4">
          <div>
            <h2 id="module-distribution-heading" class="mt-1 font-semibold text-highlighted">
              Current position
            </h2>
            <p class="mt-1 text-xs text-muted">
              Counts retain the source service's governed status boundaries.
            </p>
          </div>
          <UBadge label="Live service data" color="primary" variant="soft" />
        </div>
        <div v-if="snapshot.distribution.length" class="mt-5 space-y-3">
          <div
            v-for="item in snapshot.distribution"
            :key="item.label"
            class="grid grid-cols-[minmax(8rem,11rem)_1fr_auto] items-center gap-3 text-sm"
          >
            <span class="truncate text-muted">{{ item.label }}</span>
            <div class="h-2.5 overflow-hidden rounded-full bg-elevated">
              <div
                class="h-full rounded-full bg-primary transition-[width] duration-300"
                :style="{
                  width: `${item.value ? Math.max(3, (item.value / maximumDistributionValue) * 100) : 0}%`,
                }"
              />
            </div>
            <span class="w-8 text-right font-semibold tabular-nums text-highlighted">{{
              item.value
            }}</span>
          </div>
        </div>
        <p v-else class="mt-5 text-sm text-muted">No governed status records are present yet.</p>
      </section>

      <section aria-labelledby="module-workspaces-heading" class="emhare-panel p-4">
        <div>
          <h2 id="module-workspaces-heading" class="mt-1 font-semibold text-highlighted">
            Continue the work
          </h2>
        </div>
        <div class="mt-4 divide-y divide-muted">
          <NuxtLink
            v-for="workspace in snapshot.links"
            :key="workspace.to"
            :to="workspace.to"
            class="group grid grid-cols-[auto_1fr_auto] items-center gap-3 py-3 first:pt-0 last:pb-0"
          >
            <span class="emhare-icon-tile size-9">
              <UIcon :name="workspace.icon" class="size-4" />
            </span>
            <span class="min-w-0">
              <span class="block text-sm font-medium text-highlighted">{{ workspace.label }}</span>
              <span class="mt-0.5 block text-xs leading-5 text-muted">{{
                workspace.description
              }}</span>
            </span>
            <UIcon
              name="i-lucide-arrow-up-right"
              class="size-4 text-muted transition-colors group-hover:text-primary"
            />
          </NuxtLink>
        </div>
      </section>
    </div>
  </div>
</template>
