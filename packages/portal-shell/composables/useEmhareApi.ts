import { gatewayFetch } from "@emhare/portal-shell/utils/gateway";

import { notifyApprovalMutation } from "../utils/task-events";

export function useEmhareApi() {
  const auth = useEmhareAuth();

  async function request<T>(path: string, options: Parameters<typeof $fetch<T>>[1] = {}) {
    if (!auth.accessToken.value) {
      await auth.requireUser();
    }
    try {
      const result = await gatewayFetch<T>(path, {
        ...options,
        headers: {
          ...(options?.headers as Record<string, string> | undefined),
          ...(auth.accessToken.value ? { Authorization: `Bearer ${auth.accessToken.value}` } : {}),
        },
      });
      if (
        typeof window !== "undefined" &&
        options.method &&
        /^(post|put|patch|delete)$/i.test(options.method)
      )
        notifyApprovalMutation(path);
      return result;
    } catch (error) {
      if (statusCode(error) === 401) {
        await auth.restartLogin();
      }
      throw error;
    }
  }

  function statusCode(error: unknown) {
    const httpError = error as {
      status?: number;
      statusCode?: number;
      response?: { status?: number; statusCode?: number };
    };
    return (
      httpError?.response?.status ??
      httpError?.response?.statusCode ??
      httpError?.status ??
      httpError?.statusCode
    );
  }

  function errorMessage(error: unknown, fallback = "The request could not be completed.") {
    if (error && typeof error === "object") {
      const fetchError = error as {
        response?: { headers?: Headers };
        data?: {
          correlationId?: string;
          detail?: string;
          message?: string;
          title?: string;
          violations?: Array<{ field?: string; message?: string }>;
        };
        message?: string;
      };
      const reference =
        fetchError.response?.headers?.get?.("X-Correlation-ID") ?? fetchError.data?.correlationId;
      const suffix =
        typeof reference === "string" && /^[a-zA-Z0-9._-]{1,100}$/.test(reference)
          ? " Support reference " + reference
          : "";
      const validationMessages = fetchError.data?.violations
        ?.filter((violation) => violation.field || violation.message)
        .map((violation) => {
          const fieldLabel = violation.field
            ? violation.field
                .replace(/\[(\d+)\]/g, (_, index: string) => ` ${Number(index) + 1}`)
                .replaceAll(".", " ")
                .replace(/([a-z0-9])([A-Z])/g, "$1 $2")
                .replace(/^./, (firstCharacter) => firstCharacter.toUpperCase())
            : "Value";
          return `${fieldLabel}: ${violation.message ?? "Invalid value"}`;
        });

      if (validationMessages?.length) {
        return (
          (validationMessages.length === 1
            ? (validationMessages[0] ?? fallback)
            : validationMessages.map((message) => `• ${message}`).join("\n")) + suffix
        );
      }

      return (
        (fetchError.data?.detail ??
          fetchError.data?.message ??
          fetchError.data?.title ??
          (fetchError.response ? undefined : fetchError.message) ??
          fallback) + suffix
      );
    }
    return fallback;
  }

  return { request, errorMessage };
}
