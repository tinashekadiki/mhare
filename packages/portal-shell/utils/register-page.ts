// Author: Tinashe K
interface RegisterApi {
  request<T>(path: string, options?: { signal: AbortSignal }): Promise<T>;
}
export type RegisterParams = Record<string, string | number | boolean | null | undefined>;
const registerServicePaths = new Map([
  ["requests", "/api/notifications"],
  ["templates", "/api/notifications"],
  ["consents", "/api/notifications"],
  ["eventInbox", "/api/notifications"],
  ["providerCallbacks", "/api/notifications"],
  ["deliveryAttempts", "/api/notifications"],
  ["inAppNotifications", "/api/notifications"],

  ["applicationTypes", "/api/admissions"],
  ["approvedExamSessions", "/api/timetabling"],
  ["auditEvents", "/api/core"],
  ["loginEvents", "/api/core"],
  ["users", "/api/core"],
  ["userPrincipals", "/api/core"],
  ["studentFinanceAccounts", "/api/finance/collections"],
  ["studentEnrolments", "/api/student-records/conversions"],
  ["transferEnrolments", "/api/student-records"],
  ["serviceRegistrations", "/api/student-records"],
  ["confirmedRegistrations", "/api/student-records"],
]);
export function requestRegisterPage<T>(
  api: RegisterApi,
  resource: string,
  params: RegisterParams = {},
  lookup = false,
  signal?: AbortSignal,
) {
  const query = new URLSearchParams({ page: "0", size: "25" });
  for (const [key, value] of Object.entries(params)) {
    if (value != null && value !== "") query.set(key, String(value));
  }
  const base = registerServicePaths.get(resource) ?? "/api/academic";
  const path = `${base}/${lookup ? "lookups" : "registers"}/${encodeURIComponent(resource)}?${query}`;
  type Page = {
    items: T[];
    totalElements: number;
    counts?: { total: number; active: number; additional: number };
  };
  return signal ? api.request<Page>(path, { signal }) : api.request<Page>(path);
}

// Hydrate only the IDs already referenced by a form or visible records.
export async function registerRecordsById<T>(
  api: RegisterApi,
  resource: string,
  ids: (string | undefined | null)[],
  lookup = true,
  params: RegisterParams = {},
) {
  const unique = Array.from(new Set(ids.filter(Boolean)));
  const results: T[] = [];
  for (let start = 0; start < unique.length; start += 100) {
    const chunk = unique.slice(start, start + 100);
    const page = await requestRegisterPage<T>(
      api,
      resource,
      { ...params, ids: chunk.join(","), size: chunk.length },
      lookup,
    );
    results.push(...page.items);
  }
  return results;
}
