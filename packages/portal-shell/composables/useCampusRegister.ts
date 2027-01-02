// Author: Tinashe K
import { ref, shallowRef, watch, type Ref } from "vue";
import { requestRegisterPage, type RegisterParams } from "../utils/register-page";

type Metrics = Record<string, Record<string, number>>;
type Register = Record<string, any[]>;
type Api = Pick<ReturnType<typeof useEmhareApi>, "request" | "errorMessage">;

export function useCampusRegister<Rows extends object>(
  api: Api,
  base: string,
  register: Ref<Rows>,
  active: Ref<string>,
  tabs: Record<string, string>,
  scope: () => RegisterParams,
  recordKinds: Record<string, string> = {},
) {
  const metrics = shallowRef<Metrics>({});
  const route = useRoute();
  watch(
    () => route.query.tab,
    (tab) => {
      if (typeof tab === "string" && Object.hasOwn(tabs, tab)) active.value = tab;
    },
    { immediate: true },
  );
  const linked = shallowRef<Register>({});
  const error = ref("");
  const loading = ref(false);
  const dataset = () => tabs[active.value]!;
  const count = (name: string, key = "total") => metrics.value[name]?.[key] ?? 0;
  const current = <K extends keyof Rows & string>(resource: K): Rows[K] =>
    (linked.value[resource] ?? register.value[resource]) as Rows[K];
  const endpoint = (resource: string) => base + "/registers/" + resource;
  function loadPage(page: number, size: number, params: Record<string, string>) {
    return requestRegisterPage<any>(api, endpoint(dataset()), {
      ...scope(),
      ...params,
      page,
      size,
    });
  }
  async function linkedRecord() {
    const id = route.query.recordId;
    const kind = route.query.recordKind;
    const resource = typeof kind === "string" ? recordKinds[kind] : undefined;
    if (typeof id !== "string" || !resource) return {};
    const response = await requestRegisterPage<any>(api, endpoint(resource), { id, size: 1 });
    return { [resource]: response.items };
  }
  let sequence = 0;
  async function load(summary = true) {
    const ticket = ++sequence;
    error.value = "";
    loading.value = true;
    const name = dataset();
    (register.value as Register)[name] = [];
    const query = new URLSearchParams();
    for (const [key, value] of Object.entries(scope()))
      if (value != null && value !== "") query.set(key, String(value));
    try {
      const [response, counts, detail] = await Promise.all([
        loadPage(0, 25, {}),
        summary ? api.request<Metrics>(endpoint("summary") + "?" + query) : metrics.value,
        summary ? linkedRecord() : linked.value,
      ]);
      if (ticket !== sequence) return;
      metrics.value = counts;
      linked.value = detail;
      (register.value as Register)[name] = response.items;
      metrics.value = { ...counts, [name]: { ...counts[name], total: response.totalElements } };
    } catch (reason) {
      if (ticket !== sequence) return;
      error.value = api.errorMessage(reason, "The register could not be loaded.");
      if (summary) throw reason;
    } finally {
      if (ticket === sequence) loading.value = false;
    }
  }
  watch(active, () => void load(false));
  return { count, load, loadPage, current, loading, error };
}

export async function firstCampusOption<T>(
  api: Api,
  resource: string,
  params: RegisterParams = {},
) {
  return (await requestRegisterPage<T>(api, resource, { ...params, size: 1 }, true)).items;
}
