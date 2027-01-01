// Author: Tinashe K
import { onScopeDispose, computed, ref, shallowRef, watch, type Ref } from "vue";
import type { ApplicationPaymentRow } from "../utils/application-payment";
import type { NotificationRegister } from "../types/notifications";
import type { AdmissionsApplicationTypeSummary } from "../types/admissions";
import type {
  AcademicModuleOfferingPolicySummary,
  AcademicModuleRequirementSummary,
  AcademicSetupOverview,
  CurriculumModuleSummary,
  ProgrammeVersionSummary,
} from "../types/academic";
import { requestRegisterPage } from "../utils/register-page";
import { columnParameters, type ColumnQuery } from "../utils/table-records";

type RegisterResources = NotificationRegister &
  AcademicSetupOverview & {
    applicationPayments: ApplicationPaymentRow[];
    applicationTypes: AdmissionsApplicationTypeSummary[];
    curriculumModules: CurriculumModuleSummary[];
    programmeVersions: ProgrammeVersionSummary[];
    registrationRequirements: AcademicModuleRequirementSummary[];
    registrationOfferings: AcademicModuleOfferingPolicySummary[];
  };
type Scope = Record<string, string | number | boolean | null | undefined>;
type Register = { refresh: () => Promise<void>; loading: boolean; error: string };

/** A null scope disables the query, including while a required parent is missing. */
export function useServerRegister<Resource extends keyof RegisterResources>(
  resource: Resource,
  scope: () => Scope | null = () => ({}),
  search?: Ref<string>,
) {
  type Row = RegisterResources[Resource][number] & {
    childTypeId?: string;
    childTypeName?: string;
    hasChildren?: boolean;
    eligibleOwner?: boolean;
    eligibleParent?: boolean;
  };
  const api = useEmhareApi();
  const items = shallowRef<Row[]>([]);
  const actionRecord = shallowRef<Row[]>([]);
  const total = ref(0);
  const counts = shallowRef({ total: 0, active: 0, additional: 0 });
  const totalCredits = ref(0);
  const totalAllocations = ref(0);
  const loading = ref(false);
  const error = ref("");
  const page = ref(1);
  const size = ref(25);
  const term = ref("");
  const columns = ref<ColumnQuery>({});

  let sequence = 0;
  let requestController: AbortController | undefined;
  onScopeDispose(() => {
    sequence++;
    requestController?.abort();
  });

  if (search)
    watch(search, (value, _, onCleanup) => {
      const timer = setTimeout(() => {
        term.value = value.trim();
      }, 250);
      onCleanup(() => clearTimeout(timer));
    });
  const criteria = computed(() => {
    const params = scope();
    if (!params) return null;
    return { ...params, ...columnParameters(columns.value), search: term.value || undefined };
  });
  async function refresh() {
    const current = ++sequence;
    lastRequest = requestKey();
    requestController?.abort();
    const params = criteria.value;
    error.value = "";
    if (!params) {
      items.value = [];
      total.value = 0;
      loading.value = false;
      return;
    }
    loading.value = true;
    try {
      requestController = new AbortController();
      const signal = requestController.signal;
      const response = await requestRegisterPage<Row>(
        api,
        resource,
        { page: page.value - 1, size: size.value, ...params },
        false,
        signal,
      );
      if (current !== sequence) return;
      if (response.counts) counts.value = response.counts;
      total.value = response.totalElements;
      items.value = response.items;
      totalCredits.value = Number("totalCredits" in response ? response.totalCredits : 0);
      totalAllocations.value = Number(
        "totalAllocations" in response ? response.totalAllocations : total.value,
      );
      if (page.value > 1 && !response.items.length)
        page.value = Math.max(1, Math.ceil(total.value / size.value));
    } catch (reason) {
      if (current !== sequence) return;
      items.value = [];
      total.value = 0;
      error.value = api.errorMessage(reason);
    } finally {
      if (current === sequence) loading.value = false;
    }
  }
  watch(
    criteria,
    () => {
      page.value = 1;
    },
    { flush: "sync" },
  );
  let lastRequest = "";
  function requestKey() {
    return JSON.stringify([criteria.value, page.value, size.value]);
  }
  watch([criteria, page, size], () => {
    if (sequence && lastRequest !== requestKey()) void refresh();
  });
  const table = computed(() => ({
    report: criteria.value ? resource : undefined,
    reportFilters: criteria.value ?? undefined,
    manualPagination: true,
    serverColumns: true,
    page: page.value,
    pageSize: size.value,
    totalRecords: total.value,
    "onUpdate:page": (next: number) => {
      page.value = next;
    },
    "onUpdate:pageSize": (next: number) => {
      size.value = next;
      page.value = 1;
    },
    "onUpdate:columnsQuery": (next: ColumnQuery) => {
      columns.value = next;
    },
  }));
  async function find(id: string | null, params: Scope = {}, force = false) {
    if (!id) return;
    const existing = items.value.find((row) => row.id === id);
    if (existing && !force) return existing;
    const response = await requestRegisterPage<Row>(api, resource, { ...params, id, size: 1 });
    return response.items[0];
  }
  return {
    find,
    async prepareAction(query: URLSearchParams, kind: string, params: Scope = {}) {
      if (query.get("recordKind") !== kind) return;
      const record = await find(query.get("recordId"), params);
      if (record) actionRecord.value = [record];
    },
    get filtered() {
      return Boolean(columns.value.filters?.length || term.value);
    },
    get actionItems() {
      return [...items.value, ...actionRecord.value];
    },
    get counts() {
      return counts.value;
    },
    get totalCredits() {
      return totalCredits.value;
    },
    get totalAllocations() {
      return totalAllocations.value;
    },
    get items() {
      return items.value;
    },
    get total() {
      return total.value;
    },
    get loading() {
      return loading.value;
    },
    get error() {
      return error.value;
    },
    get table() {
      return table.value;
    },
    refresh,
  };
}

export function useServerRegisters(...registers: Register[]) {
  return {
    loading: computed(() => registers.some((register) => register.loading)),
    loadError: computed(() => registers.find((register) => register.error)?.error ?? ""),
    async refresh() {
      await Promise.all(registers.map((register) => register.refresh()));
    },
  };
}
