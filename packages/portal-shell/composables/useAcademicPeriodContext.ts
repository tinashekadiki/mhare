import type { AcademicPeriodSummary } from "../types/academic";
import { requestRegisterPage } from "../utils/register-page";
export function useAcademicPeriodContext() {
  const api = useEmhareApi();
  const period = useState<AcademicPeriodSummary | null>("selected-period", () => null);
  const selectedAcademicPeriodId = useCookie<string | null>("emhare-academic-period-id", {
    default: () => null,
    maxAge: 60 * 60 * 24 * 365,
    sameSite: "lax",
  });

  const selectedAcademicPeriod = computed(() =>
    period.value?.id === selectedAcademicPeriodId.value ? period.value : null,
  );
  const selectedAcademicYearId = computed(
    () => selectedAcademicPeriod.value?.academicYearId ?? null,
  );
  const selectedAcademicPeriodCode = computed(() => selectedAcademicPeriod.value?.code ?? null);

  function selectAcademicPeriod(academicPeriodId: string | null) {
    selectedAcademicPeriodId.value = academicPeriodId;
    void ensureAcademicPeriods().catch(() => undefined);
  }

  function matchesAcademicPeriod(record: {
    academicPeriodId?: string | null;
    academicPeriodCode?: string | null;
    id?: string | null;
    code?: string | null;
  }) {
    if (!selectedAcademicPeriodId.value) return true;
    if (record.academicPeriodId) {
      return record.academicPeriodId === selectedAcademicPeriodId.value;
    }
    if (record.academicPeriodCode) {
      return (
        Boolean(selectedAcademicPeriodCode.value) &&
        record.academicPeriodCode === selectedAcademicPeriodCode.value
      );
    }
    if (record.id) return record.id === selectedAcademicPeriodId.value;
    if (record.code)
      return (
        Boolean(selectedAcademicPeriodCode.value) &&
        record.code === selectedAcademicPeriodCode.value
      );
    return false;
  }

  async function ensureAcademicPeriods() {
    if (selectedAcademicPeriod.value) return;
    const id = selectedAcademicPeriodId.value;
    const find = async (params: { id: string } | { recommended: true }) =>
      (
        await requestRegisterPage<AcademicPeriodSummary>(api, "academicPeriods", {
          ...params,
          size: 1,
        })
      ).items[0];
    const selected = (id && (await find({ id }))) || (await find({ recommended: true }));
    if (id !== selectedAcademicPeriodId.value) return;
    period.value = selected ?? null;
    selectedAcademicPeriodId.value = period.value?.id ?? null;
  }
  return {
    selectedAcademicPeriodId,
    selectedAcademicPeriod,
    selectedAcademicYearId,
    selectedAcademicPeriodCode,
    selectAcademicPeriod,
    matchesAcademicPeriod,
    ensureAcademicPeriods,
  };
}
