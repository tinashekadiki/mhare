// Author: Tinashe K
import { reactive, watchEffect } from "vue";
import { vi } from "vitest";
import { useCompactRegisterAction } from "../../../apps/admin-portal/composables/useCompactRegisterAction";

export function compactRecordActionRoute(
  recordKind: string,
  recordId: string,
  recordScope?: string,
) {
  const route = reactive({
    path: "/operations/register",
    query: { recordKind, recordId, recordAction: "edit", recordScope } as Record<string, unknown>,
  });
  vi.stubGlobal("watchEffect", watchEffect);
  vi.stubGlobal("useRoute", () => route);
  vi.stubGlobal("useRouter", () => ({
    replace: async ({ query }: { query: Record<string, unknown> }) => {
      route.query = query;
    },
  }));
  vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => true }));
  vi.stubGlobal("useCompactRegisterAction", useCompactRegisterAction);
  return route;
}
