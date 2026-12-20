// Author: Tinashe K
import { ref } from "vue";
import type { AcademicSetupOverview } from "../types/academic";
import {
  registerRecordsById,
  requestRegisterPage,
  type RegisterParams,
} from "../utils/register-page";

type Resource = keyof AcademicSetupOverview;
type Scope = Partial<Record<Resource, RegisterParams | (string | undefined | null)[]>>;

// Form-local references only. Loading one form must never change the options of another.
export function useAcademicSetup() {
  const api = useEmhareApi();
  const overview = ref<AcademicSetupOverview>({
    academicUnits: [],
    academicUnitTypes: [],
    academicYears: [],
    academicPeriods: [],
    academicPeriodTypes: [],
    intakes: [],
    programmeTypes: [],
    programmeLevels: [],
    programmes: [],
    modules: [],
  });
  const revisions = new Map<Resource, number>();
  function remember<K extends Resource>(
    resource: K,
    record: AcademicSetupOverview[K][number] | undefined,
  ) {
    if (!record) return;
    const items = overview.value[resource] as AcademicSetupOverview[K][number][];
    const index = items.findIndex((row) => row.id === record.id);
    if (index < 0) items.push(record);
    else items[index] = record;
  }
  async function ensureOverview(scopes: Scope) {
    await Promise.all(
      (Object.keys(scopes) as Resource[]).map(async (resource) => {
        const params = scopes[resource]!;
        const revision = (revisions.get(resource) ?? 0) + 1;
        revisions.set(resource, revision);
        const records = Array.isArray(params)
          ? await registerRecordsById(api, resource, params, false)
          : (await requestRegisterPage(api, resource, { size: 1, ...params })).items;
        if (revisions.get(resource) === revision)
          Object.assign(overview.value, { [resource]: records });
      }),
    );
  }
  return { overview, ensureOverview, remember };
}
