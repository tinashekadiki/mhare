<script setup lang="ts">
import EmhareTableReport from "../reports/EmhareTableReport.vue";
import type { RegisterParams } from "../../utils/register-page";
import EmhareListingColumns from "./EmhareListingColumns.vue";
import { usePortalListing } from "../../utils/listing-columns";
import { computed, ref, useSlots, watch } from "vue";
import EmhareColumnHeader from "./EmhareColumnHeader.vue";
import {
  tableRecords,
  columnParameters,
  columnSize,
  nextColumnSort,
  nextColumnFilters,
  type ColumnQuery,
} from "../../utils/table-records";
import type { EmhareDataTableFilter, EmhareDataTableSort } from "../../types/emhare-ui";
import { FlexRender } from "@tanstack/vue-table";
defineOptions({ inheritAttrs: false });

const props = withDefaults(
  defineProps<{
    report?: string;
    reportFilters?: RegisterParams;
    data: any[];
    columns?: any[];
    loading?: boolean;
    initialPageSize?: number;
    pageSizeOptions?: number[];
    manualPagination?: boolean;
    serverColumns?: boolean;
    queryFields?: Record<string, string[] | ((row: any) => unknown)>;
    loadPage?: (
      page: number,
      size: number,
      parameters: Record<string, string>,
    ) => Promise<{ items: any[]; totalElements: number }>;
    page?: number;
    pageSize?: number;
    totalRecords?: number;
    recordKind?: string;
    recordColumn?: string;
  }>(),
  {
    columns: () => [],
    loading: false,
    initialPageSize: 25,
    pageSizeOptions: () => [10, 25, 50, 100],
    manualPagination: false,
    page: 1,
    pageSize: 25,
    totalRecords: 0,
  },
);

const emit = defineEmits<{
  "update:columnsQuery": [query: ColumnQuery];
  "update:page": [page: number];
  "update:pageSize": [pageSize: number];
}>();

const slots = useSlots();
const recordSlot = computed(() => (props.recordColumn ? props.recordColumn + "-cell" : ""));
function tableSlotNames() {
  const names = Object.keys(slots).filter((name) => name !== "toolbar");
  if (recordSlot.value && !Object.hasOwn(slots, recordSlot.value)) names.push(recordSlot.value);
  return names;
}

const internalPage = ref(1);
const internalPageSize = ref(props.initialPageSize);
const currentPage = computed({
  get: () => (props.manualPagination ? Math.max(1, props.page) : internalPage.value),
  set: (value: number) => {
    if (props.manualPagination) emit("update:page", value);
    else internalPage.value = value;
  },
});
const currentPageSize = computed({
  get: () => (props.manualPagination ? props.pageSize : internalPageSize.value),
  set: (value: number) => {
    if (props.manualPagination) {
      emit("update:pageSize", value);
      emit("update:page", 1);
    } else {
      internalPageSize.value = value;
      internalPage.value = 1;
    }
  },
});
const filters = ref<EmhareDataTableFilter[]>([]);
const sort = ref<EmhareDataTableSort[]>([]);
const widths = ref<Record<string, number | undefined>>({});
function selectable(column: any) {
  return (
    typeof column.accessorKey === "string" &&
    typeof column.header === "string" &&
    column.enableHiding !== false &&
    !["action", "actions", "select", "selection"].includes(column.accessorKey)
  );
}
const choices = computed(() =>
  props.columns.filter(selectable).map((column) => ({
    key: column.accessorKey,
    label: column.header,
    hidden: column.hidden === true,
  })),
);
const headers = computed(() =>
  displayColumns.value.filter(
    (column) =>
      column.accessorKey &&
      typeof column.header === "string" &&
      !slots[(column.id ?? column.accessorKey) + "-header"],
  ),
);
const displayColumns = computed(() =>
  selectedColumns.value.map((column) => {
    const size = columnSize(widths.value[column.accessorKey]);
    if (!column.accessorKey || (!widths.value[column.accessorKey] && column.meta?.style))
      return column;
    const meta = column.meta;
    return {
      ...column,
      meta: {
        ...meta,
        style: { ...meta?.style, th: { ...size, overflowWrap: "normal" }, td: size },
      },
    };
  }),
);
// Reuse the parent’s first page only for its original, unfiltered request.
const remotePage = ref<{ items: any[]; totalElements: number }>();
const fetching = ref(false);
const pageError = ref(false);
const search = ref("");
const retry = ref(0);
const parameters = computed(() => {
  const params = columnParameters({ filters: filters.value, sort: sort.value });
  if (search.value.trim()) params.search = search.value.trim();
  return params;
});
const useFirstPage = computed(
  () =>
    internalPage.value === 1 &&
    internalPageSize.value === props.initialPageSize &&
    !Object.keys(parameters.value).length,
);
watch(
  () => props.data,
  () => {
    if (!props.manualPagination) internalPage.value = 1;
  },
);
watch(search, () => {
  internalPage.value = 1;
});
watch(
  [parameters, internalPage, internalPageSize, retry, () => props.data, () => props.totalRecords],
  ([params, page, size], previous, onCleanup) => {
    const load = props.loadPage;
    if (!load) return;
    pageError.value = false;
    fetching.value = false;
    remotePage.value = undefined;
    if (useFirstPage.value) return;
    let stale = false;
    fetching.value = true;
    async function request() {
      try {
        const result = await load!(page - 1, size, params);
        if (!stale) remotePage.value = result;
      } catch {
        if (!stale) pageError.value = true;
      } finally {
        if (!stale) fetching.value = false;
      }
    }
    const previousParams = previous[0];
    const typing = Object.keys(params).some(
      (key) =>
        (key === "search" || key.startsWith("filter.")) && params[key] !== previousParams?.[key],
    );
    const timer = typing ? setTimeout(request, 250) : undefined;
    if (!typing) void request();
    onCleanup(() => {
      stale = true;
      clearTimeout(timer);
    });
  },
);
const sourceRows = computed(() =>
  !props.loadPage || useFirstPage.value ? props.data : (remotePage.value?.items ?? []),
);
const paged = computed(() => props.manualPagination || Boolean(props.loadPage));
const filtered = computed(() =>
  paged.value
    ? sourceRows.value
    : tableRecords(
        sourceRows.value,
        { filters: filters.value, sort: sort.value },
        props.queryFields,
      ),
);
function columnsChanged() {
  if (pageError.value) retry.value++;
  if (props.serverColumns)
    emit("update:columnsQuery", { filters: filters.value, sort: sort.value });
  currentPage.value = 1;
}
function setFilter(key: string, value: string) {
  filters.value = nextColumnFilters({ filters: filters.value }, key, value);
  columnsChanged();
}
function sortBy(key: string) {
  sort.value = nextColumnSort({ sort: sort.value }, key);
  columnsChanged();
}
const totalRecordCount = computed(() => {
  if (props.loadPage && !useFirstPage.value) return remotePage.value?.totalElements ?? 0;
  return paged.value ? props.totalRecords : filtered.value.length;
});
const pageCount = computed(() =>
  Math.max(1, Math.ceil(totalRecordCount.value / currentPageSize.value)),
);
const paginatedData = computed(() => {
  if (paged.value) return filtered.value;
  const start = (currentPage.value - 1) * currentPageSize.value;
  return filtered.value.slice(start, start + currentPageSize.value);
});
const listing = usePortalListing(
  () => choices.value,
  () => paginatedData.value,
  () => undefined,
  () => props.recordKind ?? "",
  (keys) => {
    const removed = (key: string) =>
      choices.value.some((column) => column.key === key) && !keys.includes(key);
    if (
      filters.value.some((item) => removed(item.key)) ||
      sort.value.some((item) => removed(item.key))
    ) {
      filters.value = filters.value.filter((item) => !removed(item.key));
      sort.value = sort.value.filter((item) => !removed(item.key));
      columnsChanged();
    }
  },
);
const selectedColumns = computed<any[]>(() => {
  const active = listing.visible.value;
  const selected = props.columns.filter(
    (column) => !selectable(column) || active.includes(column.accessorKey),
  );
  const extra = listing.fields.value
    .filter((field) => field.source && active.includes(field.key))
    .map((field) => ({
      header: field.label,
      id: field.key,
      accessorKey: field.key,
      enableSorting: false,
      enableColumnFilter: false,
      cell: ({ row }: { row: { original: Record<string, unknown> } }) =>
        listing.read(row.original, field.key),
    }));
  const actions = selected.findIndex((column) =>
    ["actions", "action"].includes(column.id ?? column.accessorKey),
  );
  selected.splice(actions === -1 ? selected.length : actions, 0, ...extra);
  return selected;
});
const pageSizeItems = computed(() =>
  props.pageSizeOptions.map((value) => ({
    label: `${value} per page`,
    value,
  })),
);
</script>

<template>
  <div class="min-w-0 overflow-hidden bg-default" data-emhare-paginated-table>
    <EmhareTableReport
      v-if="report"
      :key="report"
      :resource="report"
      :criteria="{ ...parameters, ...reportFilters }"
      :total="totalRecordCount"
    />
    <div
      v-if="loadPage || choices.length"
      class="flex flex-wrap items-center justify-end gap-2 p-2"
    >
      <input
        v-if="loadPage"
        type="search"
        v-model="search"
        aria-label="Search register"
        placeholder="Search register…"
        class="mr-auto w-full max-w-sm rounded border border-muted bg-default px-3 py-1.5 text-sm focus:border-primary"
      />
      <slot name="toolbar" />
      <EmhareListingColumns
        :fields="listing.fields.value"
        :visible="listing.visible.value"
        :loading="listing.loading.value"
        :failed="listing.failed.value"
        @select="listing.select"
        @retry="listing.retry"
      />
    </div>
    <p v-if="pageError" role="alert" class="p-3 text-error">
      Records could not be loaded.
      <button type="button" class="underline" @click="retry++">Retry</button>
    </p>
    <UTable
      v-bind="$attrs"
      :data="paginatedData"
      :columns="displayColumns"
      :loading="loading || fetching"
    >
      <template v-for="column in headers" #[`${column.id??column.accessorKey}-header`]>
        <EmhareColumnHeader
          :label="column.header"
          :sortable="(!manualPagination || serverColumns) && column.enableSorting !== false"
          :filterable="(!manualPagination || serverColumns) && column.enableColumnFilter !== false"
          :width="widths[column.accessorKey]"
          :direction="sort.find((item) => item.key === column.accessorKey)?.direction"
          :filter="String(filters.find((item) => item.key === column.accessorKey)?.value ?? '')"
          @sort="sortBy(column.accessorKey)"
          @filter="setFilter(column.accessorKey, $event)"
          @resize="widths[column.accessorKey] = $event"
        />
      </template>
      <template v-for="slotName in tableSlotNames()" #[slotName]="slotProperties">
        <EmhareCompactRecordLink
          :kind="slotName === recordSlot ? recordKind : undefined"
          :record-id="slotProperties?.row?.original.id"
          :deleted="slotProperties?.row?.original.deleted === true"
        >
          <slot :name="slotName" v-bind="slotProperties ?? {}">
            <FlexRender
              v-if="slotProperties?.cell"
              :render="slotProperties.cell.column.columnDef.cell"
              :props="slotProperties.cell.getContext()"
            />
          </slot>
        </EmhareCompactRecordLink>
      </template>
    </UTable>

    <div
      v-if="totalRecordCount"
      class="flex flex-wrap items-center justify-between gap-2 border-t border-emhare-border px-3 py-2 text-sm text-muted"
      data-emhare-pagination
    >
      <span>
        {{ (currentPage - 1) * currentPageSize + 1 }}–{{
          Math.min(currentPage * currentPageSize, totalRecordCount)
        }}
        of {{ totalRecordCount }} {{ totalRecordCount === 1 ? "record" : "records"
        }}<template v-if="pageCount > 1"> · Page {{ currentPage }} of {{ pageCount }}</template>
      </span>
      <div class="flex flex-wrap items-center justify-end gap-2">
        <USelect
          v-if="pageCount > 1 || totalRecordCount > Math.min(...pageSizeOptions)"
          v-model="currentPageSize"
          :items="pageSizeItems"
          class="w-36"
          aria-label="Rows per page"
        />
        <UPagination
          v-if="pageCount > 1"
          :page="currentPage"
          :items-per-page="currentPageSize"
          :total="totalRecordCount"
          @update:page="currentPage = $event"
        />
      </div>
    </div>
  </div>
</template>
