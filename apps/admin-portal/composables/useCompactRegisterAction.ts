// Author: Tinashe K
import {
  compactActionRule,
  compactWorkflowAction,
  compactWorkflowAvailable,
  compactWorkflowPermitted,
  type CompactAction,
} from "../utils/compact-register-actions";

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
    prepare?: (scope: unknown, recordId: string) => void,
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
        prepare?.(recordScope, recordId);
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

  function bindWorkflow<RecordType extends { id: string; status?: string }>(
    kind: string,
    records: () => readonly RecordType[],
    handlers: Record<string, (record: RecordType) => unknown>,
    facts: (record: RecordType) => Record<string, string | undefined> = (record) => ({
      Status: record.status,
    }),
    prepare?: (record: RecordType) => void,
  ) {
    watchEffect(
      () => {
        const { recordKind, recordId, recordAction, ...query } = route.query;
        if (
          handling ||
          recordKind !== kind ||
          typeof recordId !== "string" ||
          typeof recordAction !== "string"
        )
          return;
        const action = compactWorkflowAction(kind, recordAction);
        if (!action || !Object.hasOwn(handlers, recordAction)) return;
        if (!compactWorkflowPermitted(action, auth.hasPermission)) return;
        const record = records().find(({ id }) => id === recordId);
        if (!record) return;
        handling = true;
        void (async () => {
          try {
            await router.replace({ path: route.path, query });
            if (!compactWorkflowAvailable(action, facts(record), auth.hasPermission)) {
              await showError(
                "Record action is unavailable",
                "The record has changed. Open Details again to see its current actions.",
              );
              return;
            }
            prepare?.(record);
            await handlers[recordAction]!(record);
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

  return { bind, bindWorkflow };
}
