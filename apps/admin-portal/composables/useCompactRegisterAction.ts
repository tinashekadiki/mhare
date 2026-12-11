// Author: Tinashe K
import { compactActionRule, type CompactAction } from "../utils/compact-register-actions";

export function useCompactRegisterAction() {
  const route = useRoute();
  const router = useRouter();
  const auth = useEmhareAuth();
  const { showError } = useEmhareConfirm();
  let handling = false;

  function bind<RecordType extends { id: string; status?: string }>(
    kind: string,
    records: () => readonly RecordType[],
    handlers: Partial<Record<CompactAction, (record: RecordType) => unknown>>,
    prepare?: (scope: unknown) => void,
    recordStatus: (record: RecordType) => string | undefined = (record) => record.status,
  ) {
    watchEffect(
      () => {
        const { recordKind, recordId, recordAction, recordScope, ...query } = route.query;
        if (handling || recordKind !== kind || typeof recordId !== "string") return;
        if (recordAction !== "edit" && recordAction !== "delete") return;
        const rule = compactActionRule(kind, recordAction);
        const handler = handlers[recordAction];
        if (!rule || !handler || !auth.hasPermission(rule.permission)) return;
        prepare?.(recordScope);
        const record = records().find(({ id }) => id === recordId);
        if (!record || (rule.status && recordStatus(record) !== rule.status)) return;
        handling = true;
        void (async () => {
          try {
            await router.replace({ path: route.path, query });
            await handler(record);
          } catch (error) {
            await showError(
              "Record action could not be opened",
              error instanceof Error ? error.message : "",
            );
          } finally {
            handling = false;
          }
        })();
      },
      { flush: "post" },
    );
  }

  return { bind };
}
