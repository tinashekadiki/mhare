export default defineNuxtConfig({
  extends: ["../../packages/portal-shell"],
  compatibilityDate: "2026-08-06",
  devtools: { enabled: false },
  app: {
    baseURL: process.env.NUXT_APP_BASE_URL ?? "/",
    head: {
      title: "eMhare Student",
      meta: [{ name: "viewport", content: "width=device-width, initial-scale=1" }],
    },
  },
});
