// Author: Tinashe K
import { ref } from "vue";

// Shared by the client-only portal shell. Never retain paths, payloads or credentials.
export const slowGatewayRequests = ref(0);

export function gatewayBaseUrl() {
  return (
    import.meta.env.NUXT_PUBLIC_API_BASE ??
    import.meta.env.VITE_EMHARE_API_BASE ??
    "http://localhost:8080"
  );
}

export async function gatewayFetch<T>(path: string, options: Parameters<typeof $fetch<T>>[1] = {}) {
  let visible = false;
  const delay = setTimeout(() => {
    visible = true;
    slowGatewayRequests.value++;
  }, 300);
  try {
    return await $fetch<T>(path, { ...options, baseURL: gatewayBaseUrl() });
  } finally {
    clearTimeout(delay);
    if (visible) slowGatewayRequests.value--;
  }
}
