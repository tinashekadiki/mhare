// Author: Tinashe K
import { reactive, ref, watchEffect } from "vue";
import { vi } from "vitest";
import { useCompactRegisterAction } from "../../../apps/admin-portal/composables/useCompactRegisterAction";

export function compactRecordActionRoute(
  recordKind: string,
  recordId: string,
  recordScope?: string,
  recordAction = "edit",
) {
  const route = reactive({
    path: "/operations/register",
    query: { recordKind, recordId, recordAction, recordScope } as Record<string, unknown>,
  });
  vi.stubGlobal("watchEffect", watchEffect);
  vi.stubGlobal("useRoute", () => route);
  vi.stubGlobal("useRouter", () => ({
    replace: async ({ query }: { query: Record<string, unknown> }) => {
      route.query = query;
    },
  }));
  vi.stubGlobal("useEmhareAuth", () => ({
    hasPermission: () => true,
    isSystemAdministrator: ref(true),
  }));
  vi.stubGlobal("useCompactRegisterAction", useCompactRegisterAction);
  return route;
}
