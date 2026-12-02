// Author: Tinashe K
export function gatewayBaseUrl() {
  return (
    import.meta.env.NUXT_PUBLIC_API_BASE ??
    import.meta.env.VITE_EMHARE_API_BASE ??
    "http://localhost:8080"
  );
}

export function gatewayFetch<T>(path: string, options: Parameters<typeof $fetch<T>>[1] = {}) {
  return $fetch<T>(path, { ...options, baseURL: gatewayBaseUrl() });
}
