<!-- Author: Tinashe K -->
<script setup lang="ts">
import {
  loadOperationsOverview,
  operationalDashboardModules,
  type OperationalDashboardDistribution,
  type OperationalDashboardSnapshot,
} from "@emhare/portal-shell/utils/operational-dashboard";

defineOptions({ name: "OperationsDashboardPage" });
definePageMeta({ layout: "dashboard" });

const route = useRoute();
const api = useEmhareApi();
const { canAccessDashboardModule } = useOperationsAccess();
// Only modules the user can open are loaded and shown, matching the sidebar.
const accessibleModules = operationalDashboardModules.filter((module) =>
  canAccessDashboardModule(module.key, module.dashboardPath),
);
const academicPeriodContext = useAcademicPeriodContext();
const loading = ref(true);
const refreshedAt = ref("");
const loadingModuleKeys = ref(new Set(accessibleModules.map((module) => module.key)));
const modules = ref<OperationalDashboardSnapshot[]>(
  accessibleModules.map((module) => ({
    ...module,
    available: false,
    generatedAt: "",
    scopeNote: "",
    metrics: [],
    actions: [],
    distribution: [],
    links: [],
  })),
);

const accessRestricted = computed(() => route.query.access === "restricted");
const chartModuleKeys = ["documents", "student-records", "academic-setup", "admissions"];
// A module can still refuse a specific report (HTTP 403).
const displayModules = computed(() => modules.value.filter((module) => !module.forbidden));
const chartModules = computed(() =>
  displayModules.value
    .filter((module) => chartModuleKeys.includes(module.key))
    .sort((left, right) => chartModuleKeys.indexOf(left.key) - chartModuleKeys.indexOf(right.key)),
);
const summaryModules = computed(() =>
  displayModules.value.filter((module) => !chartModuleKeys.includes(module.key)),
);
const availableModuleCount = computed(
  () => displayModules.value.filter((module) => module.available).length,
);
const attentionQueueCount = computed(() =>
  modules.value
    .filter((module) => module.available)
    .flatMap((module) => module.actions)
    .reduce((total, action) => total + action.value, 0),
);
const coveragePercentage = computed(() =>
  displayModules.value.length
    ? Math.round((availableModuleCount.value / displayModules.value.length) * 100)
    : 0,
);

const revisions = new Map<string, number>();
onMounted(loadDashboard);
watch(academicPeriodContext.selectedAcademicPeriodId, () => void loadDashboard(true));

async function loadDashboard(periodOnly = false) {
  await Promise.all(
    accessibleModules.map(async (module, index) => {
      if (periodOnly && module.key !== "student-records") return;
      const ticket = (revisions.get(module.key) ?? 0) + 1;
      revisions.set(module.key, ticket);
      loadingModuleKeys.value.add(module.key);
      loading.value = true;
      const [loadedModule] = await loadOperationsOverview(api, [module.key], {
        academicPeriodId: academicPeriodContext.selectedAcademicPeriodId.value,
      });
      if (ticket !== revisions.get(module.key)) return;
      if (loadedModule) modules.value[index] = loadedModule;
      loadingModuleKeys.value.delete(module.key);
    }),
  );
  if (!periodOnly) refreshedAt.value = new Date().toISOString();
  loading.value = loadingModuleKeys.value.size > 0;
}

function refreshedAtLabel() {
  if (!refreshedAt.value) return "Not yet refreshed";
  return `Updated ${new Date(refreshedAt.value).toLocaleString()}`;
}

function moduleSummaryMetrics(module: OperationalDashboardSnapshot) {
  return module.summaryMetrics?.length ? module.summaryMetrics : module.metrics.slice(0, 2);
}

function metricValue(module: OperationalDashboardSnapshot, label: string) {
  return module.metrics.find((metric) => metric.label === label)?.value ?? 0;
}

function actionValue(module: OperationalDashboardSnapshot, label: string) {
  return module.actions.find((action) => action.label === label)?.value ?? 0;
}

function percentage(value: number, total: number) {
  return total > 0 ? Math.round((value / total) * 100) : 0;
}

function documentVerificationPercentage(module: OperationalDashboardSnapshot) {
  return percentage(
    metricValue(module, "Verified uploads"),
    metricValue(module, "Uploaded evidence"),
  );
}

function registrationTrend(module: OperationalDashboardSnapshot) {
  return module.trend?.length ? module.trend : module.distribution.slice(0, 6);
}

function lineChartPoints(module: OperationalDashboardSnapshot) {
  const trend = registrationTrend(module);
  if (!trend.length) return "10,76 230,76";
  const maximum = Math.max(...trend.map((point) => point.value), 1);
  if (trend.length === 1) {
    const y = 76 - (trend[0]!.value / maximum) * 56;
    return `10,${y.toFixed(1)} 230,${y.toFixed(1)}`;
  }
  return trend
    .map((point, index) => {
      const x = 10 + (index * 220) / (trend.length - 1);
      const y = 76 - (point.value / maximum) * 56;
      return `${x.toFixed(1)},${y.toFixed(1)}`;
    })
    .join(" ");
}

function lineChartArea(module: OperationalDashboardSnapshot) {
  const points = lineChartPoints(module);
  const coordinates = points.split(" ");
  const firstX = coordinates[0]?.split(",")[0] ?? "10";
  const lastX = coordinates.at(-1)?.split(",")[0] ?? "230";
  return `M ${firstX} 82 L ${points.replaceAll(",", " ")} L ${lastX} 82 Z`;
}

function barWidth(value: number, rows: OperationalDashboardDistribution[]) {
  const maximum = Math.max(...rows.map((row) => row.value), 1);
  return Math.max(value > 0 ? 12 : 3, Math.round((value / maximum) * 100));
}

function academicRows(module: OperationalDashboardSnapshot) {
  return module.summaryMetrics?.slice(0, 4) ?? [];
}

function admissionsFunnel(module: OperationalDashboardSnapshot) {
  return [
    { label: "Applications", value: metricValue(module, "Applications"), width: 100 },
    { label: "Verification", value: actionValue(module, "Verification"), width: 82 },
    { label: "Academic review", value: actionValue(module, "Academic review"), width: 64 },
    { label: "Accepted", value: actionValue(module, "Accepted for conversion"), width: 46 },
  ];
}
</script>

<template>
  <UDashboardPanel>
    <template #header>
      <UDashboardToolbar class="emhare-workspace-masthead">
        <template #left>
          <p class="text-xs font-medium text-muted">{{ refreshedAtLabel() }}</p>
        </template>
        <template #right>
          <UButton
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            aria-label="Refresh Operations dashboard"
            :loading="loading"
            class="rounded-xl"
            @click="loadDashboard()"
          />
        </template>
      </UDashboardToolbar>
    </template>

    <template #body>
      <UContainer
        data-testid="operations-dashboard-content"
        class="min-h-full w-full max-w-none space-y-4 bg-emhare-canvas px-3 py-3 sm:px-4 [--ui-primary:var(--ui-color-primary-800)]"
      >
        <h1 class="sr-only">Operations</h1>
        <UAlert
          v-if="accessRestricted"
          color="warning"
          variant="subtle"
          icon="i-lucide-triangle-alert"
          title="Access restricted"
          description="Your assigned role does not include that operational workspace. Dashboards below only show data your current permissions can read."
        />

        <section
          data-testid="operations-analytics-widget"
          aria-labelledby="operations-heading"
          class="rounded-xl bg-emhare-navy p-3 text-white"
        >
          <div
            data-testid="operations-executive-overview"
            class="flex flex-wrap items-center gap-x-6 gap-y-2"
          >
            <h2 id="operations-heading" class="text-lg font-semibold">Institution pulse</h2>
            <p class="text-sm">
              <strong class="tabular-nums"
                >{{ availableModuleCount }} of {{ displayModules.length }}</strong
              >
              services reporting
            </p>
            <p class="text-sm">
              <strong class="tabular-nums">{{ attentionQueueCount }}</strong> open workload signals
            </p>
            <p class="text-sm">
              <strong class="tabular-nums">{{ coveragePercentage }}%</strong> operational coverage
            </p>
          </div>
        </section>

        <section v-if="chartModules.length" aria-label="Operational analytics">
          <div class="grid gap-3 md:grid-cols-2 2xl:grid-cols-4">
            <article
              v-for="module in chartModules"
              :key="module.key"
              data-testid="operations-analytics-widget"
              class="group flex min-h-[14rem] flex-col overflow-hidden emhare-panel transition duration-200 hover:-translate-y-0.5 hover:border-[#c6d4e6] hover:shadow-[0_14px_30px_rgba(15,35,70,0.09)]"
            >
              <div
                :data-testid="`operations-module-${module.key}`"
                class="flex min-h-0 flex-1 flex-col p-3"
              >
                <header class="flex items-start gap-3">
                  <span class="emhare-icon-tile size-10">
                    <UIcon :name="module.icon" class="size-[1.15rem]" />
                  </span>
                  <div class="min-w-0 flex-1">
                    <h3
                      class="mt-0.5 line-clamp-2 text-[0.95rem] font-semibold leading-5 text-emhare-ink"
                    >
                      {{ module.label }}
                    </h3>
                  </div>
                  <UBadge
                    v-if="loadingModuleKeys.has(module.key) || !module.available"
                    :label="loadingModuleKeys.has(module.key) ? 'Loading' : 'Unavailable'"
                    :color="loadingModuleKeys.has(module.key) ? 'neutral' : 'error'"
                    variant="subtle"
                    size="xs"
                  />
                </header>

                <div
                  v-if="loadingModuleKeys.has(module.key)"
                  class="mt-5 grid flex-1 grid-cols-2 gap-3"
                >
                  <USkeleton class="h-20 rounded-xl" />
                  <USkeleton class="h-20 rounded-xl" />
                  <USkeleton class="col-span-2 h-16 rounded-xl" />
                </div>

                <UAlert
                  v-else-if="!module.available"
                  class="mt-5"
                  color="error"
                  variant="soft"
                  title="Metrics not available"
                  :description="module.errorMessage"
                />

                <template v-else-if="module.key === 'documents'">
                  <div
                    data-testid="document-verification-donut"
                    class="mt-4 flex flex-1 items-center gap-5"
                  >
                    <div class="relative size-32 shrink-0">
                      <svg
                        viewBox="0 0 120 120"
                        class="size-full -rotate-90"
                        role="img"
                        aria-label="Document verification rate"
                      >
                        <circle
                          cx="60"
                          cy="60"
                          r="46"
                          fill="none"
                          stroke="#edf2f7"
                          stroke-width="12"
                        />
                        <circle
                          cx="60"
                          cy="60"
                          r="46"
                          fill="none"
                          stroke="#12a981"
                          stroke-linecap="round"
                          stroke-width="12"
                          pathLength="100"
                          :stroke-dasharray="`${documentVerificationPercentage(module)} 100`"
                        />
                      </svg>
                      <div class="absolute inset-0 grid place-content-center text-center">
                        <strong class="text-2xl font-bold tabular-nums text-[#0b1730]"
                          >{{ documentVerificationPercentage(module) }}%</strong
                        >
                        <span
                          class="text-[0.62rem] font-semibold uppercase tracking-wide text-[#7a889e]"
                          >verified</span
                        >
                      </div>
                    </div>
                    <div class="min-w-0 flex-1 space-y-3">
                      <div>
                        <p class="text-2xl font-semibold tabular-nums text-emhare-ink">
                          {{ metricValue(module, "Uploaded evidence") }}
                        </p>
                        <p class="text-xs text-[#718096]">Uploaded evidence</p>
                      </div>
                      <div class="flex items-center gap-2 text-xs text-[#52627a]">
                        <span class="size-2 rounded-full bg-[#12a981]" />
                        {{ metricValue(module, "Verified uploads") }} verified
                      </div>
                      <div class="flex items-center gap-2 text-xs text-[#52627a]">
                        <span class="size-2 rounded-full bg-[#f4a62a]" />
                        {{ actionValue(module, "Verification queue") }} awaiting review
                      </div>
                    </div>
                  </div>
                </template>

                <template v-else-if="module.key === 'student-records'">
                  <div data-testid="registration-trend-chart" class="mt-4 flex flex-1 flex-col">
                    <div class="flex items-end justify-between">
                      <div>
                        <p class="text-2xl font-semibold tabular-nums text-emhare-ink">
                          {{ metricValue(module, "Registration records") }}
                        </p>
                        <p class="text-xs text-[#718096]">Registration records</p>
                      </div>
                      <span
                        class="rounded-full bg-[#f0ebff] px-2.5 py-1 text-[0.65rem] font-semibold text-[#6d28d9]"
                        >Last 6 active months</span
                      >
                    </div>
                    <svg
                      viewBox="0 0 240 92"
                      class="mt-3 h-24 w-full overflow-visible"
                      role="img"
                      aria-label="Student registration trend over time"
                    >
                      <defs>
                        <linearGradient id="registration-area" x1="0" y1="0" x2="0" y2="1">
                          <stop offset="0%" stop-color="#6d28d9" stop-opacity="0.24" />
                          <stop offset="100%" stop-color="#6d28d9" stop-opacity="0" />
                        </linearGradient>
                      </defs>
                      <path d="M 10 76 H 230" stroke="#e7eaf0" stroke-width="1" />
                      <path :d="lineChartArea(module)" fill="url(#registration-area)" />
                      <polyline
                        :points="lineChartPoints(module)"
                        fill="none"
                        stroke="#5421a8"
                        stroke-linecap="round"
                        stroke-linejoin="round"
                        stroke-width="3"
                      />
                    </svg>
                    <div
                      class="mt-auto flex justify-between text-[0.62rem] font-medium text-[#8491a5]"
                    >
                      <span v-for="point in registrationTrend(module)" :key="point.label">{{
                        point.label
                      }}</span>
                    </div>
                  </div>
                </template>

                <template v-else-if="module.key === 'academic-setup'">
                  <div data-testid="academic-capacity-bars" class="mt-4 flex flex-1 flex-col">
                    <div class="flex items-center justify-between">
                      <p class="text-xs font-semibold text-[#52627a]">Active units by type</p>
                      <span class="text-[0.62rem] uppercase tracking-wide text-[#8a97aa]"
                        >Structure capacity</span
                      >
                    </div>
                    <div class="mt-4 space-y-3.5">
                      <div
                        v-for="(metric, index) in academicRows(module)"
                        :key="metric.label"
                        data-testid="operations-summary-metric"
                      >
                        <div class="mb-1.5 flex items-center justify-between text-xs">
                          <span
                            data-testid="operations-summary-label"
                            class="font-medium text-[#52627a]"
                            >{{ metric.label }}</span
                          >
                          <span
                            data-testid="operations-summary-value"
                            class="font-semibold tabular-nums text-emhare-ink"
                            >{{ metric.value }}</span
                          >
                        </div>
                        <div class="h-2.5 overflow-hidden rounded-full bg-[#eef2f7]">
                          <div
                            class="h-full rounded-full transition-all duration-700"
                            :class="
                              index % 3 === 0
                                ? 'bg-[#2563eb]'
                                : index % 3 === 1
                                  ? 'bg-[#13a881]'
                                  : 'bg-[#f4a62a]'
                            "
                            :style="{ width: `${barWidth(metric.value, academicRows(module))}%` }"
                          />
                        </div>
                      </div>
                    </div>
                  </div>
                </template>

                <template v-else-if="module.key === 'admissions'">
                  <div data-testid="admissions-conversion-funnel" class="mt-4 flex flex-1 flex-col">
                    <div class="mb-3 flex items-end justify-between">
                      <div>
                        <p class="text-2xl font-semibold tabular-nums text-emhare-ink">
                          {{ metricValue(module, "Applications") }}
                        </p>
                        <p class="text-xs text-[#718096]">Applications in pipeline</p>
                      </div>
                      <UIcon name="i-lucide-filter" class="size-4 text-[#ea8a16]" />
                    </div>
                    <div class="space-y-1.5">
                      <div
                        v-for="(stage, index) in admissionsFunnel(module)"
                        :key="stage.label"
                        class="mx-auto"
                        :style="{ width: `${stage.width}%` }"
                      >
                        <div
                          class="flex h-8 items-center justify-between px-4 text-[0.68rem] font-semibold text-white"
                          :class="
                            index === 0
                              ? 'bg-[#173e8f]'
                              : index === 1
                                ? 'bg-[#2563eb]'
                                : index === 2
                                  ? 'bg-[#12a981]'
                                  : 'bg-[#ea8a16]'
                          "
                          style="
                            clip-path: polygon(6% 0, 94% 0, 100% 50%, 94% 100%, 6% 100%, 0 50%);
                          "
                        >
                          <span class="truncate">{{ stage.label }}</span>
                          <span class="tabular-nums">{{ stage.value }}</span>
                        </div>
                      </div>
                    </div>
                  </div>
                </template>
              </div>

              <NuxtLink
                :to="module.dashboardPath"
                :aria-label="`Open ${module.label} dashboard`"
                class="flex items-center justify-between border-t border-[#e8edf4] px-3 py-2 text-xs font-semibold text-[#173e8f] transition hover:bg-[#f7f9fc] hover:text-[#0b2e70]"
              >
                <span>Open dashboard</span>
                <UIcon
                  name="i-lucide-arrow-up-right"
                  class="size-4 transition-transform group-hover:translate-x-0.5 group-hover:-translate-y-0.5"
                />
              </NuxtLink>
            </article>
          </div>
        </section>
        <section
          v-if="summaryModules.length"
          data-testid="operations-service-summaries"
          aria-labelledby="operations-service-summary-heading"
          class="emhare-panel"
        >
          <h2 id="operations-service-summary-heading" class="px-3 py-2 font-semibold">
            Service summaries
          </h2>
          <ul class="divide-y divide-default border-t border-default">
            <li
              v-for="module in summaryModules"
              :key="module.key"
              :data-testid="`operations-module-${module.key}`"
              class="flex flex-wrap items-center gap-x-4 gap-y-1 px-3 py-2"
            >
              <h3 class="flex min-w-44 flex-1 items-center gap-2 text-sm font-semibold">
                <UIcon :name="module.icon" class="size-4 shrink-0 text-primary" />
                {{ module.label }}
              </h3>
              <p v-if="loadingModuleKeys.has(module.key)" class="flex-1 text-sm text-muted">
                Loading
              </p>
              <p v-else-if="!module.available" class="flex-1 text-sm text-error">
                Unavailable <span v-if="module.errorMessage">· {{ module.errorMessage }}</span>
              </p>
              <dl v-else class="flex flex-[2] flex-wrap gap-x-4 gap-y-1 text-sm">
                <div
                  v-for="metric in moduleSummaryMetrics(module)"
                  :key="metric.label"
                  class="flex items-baseline gap-1"
                >
                  <dt class="text-muted">{{ metric.label }}</dt>
                  <dd class="font-semibold tabular-nums">{{ metric.value }}</dd>
                </div>
              </dl>
              <UButton
                :to="module.dashboardPath"
                :aria-label="`Open ${module.label} dashboard`"
                label="Open dashboard"
                trailing-icon="i-lucide-arrow-up-right"
                color="primary"
                variant="ghost"
              />
            </li>
          </ul>
        </section>
      </UContainer>
    </template>
  </UDashboardPanel>
</template>
