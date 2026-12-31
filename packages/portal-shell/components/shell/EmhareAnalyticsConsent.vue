<script setup lang="ts">
// Author: Tinashe K
import { computed, onMounted, onUnmounted, ref, watch } from "vue";

type Preference = "granted" | "denied";
type Clarity = ((...args: unknown[]) => void) & { q?: unknown[][] };
const browser = window as Window & { clarity?: Clarity };
const props = defineProps<{ projectId: string }>();
const enabled = /^[a-z0-9]{6,32}$/.test(props.projectId);
const preferenceKey = "emhare:analytics:" + props.projectId;
const route = useRoute();
const router = useRouter();
let removeGuard: (() => void) | undefined;
const preference = ref<Preference>();
const editing = ref(false);
let script: HTMLScriptElement | undefined;

function openSettings() {
  editing.value = true;
}
defineExpose({ openSettings });

// Masking covers page content. Keep credentials, record identifiers and query values out of URLs.
function canRecord(page: Pick<typeof route, "fullPath" | "params">) {
  return (
    !/^\/(auth|references)(\/|$)/i.test(page.fullPath) &&
    !/[?#]/.test(page.fullPath) &&
    Object.keys(page.params).length === 0
  );
}
const eligible = computed(() => canRecord(route));

function readPreference() {
  try {
    const value = localStorage.getItem(preferenceKey);
    return value === "granted" || value === "denied" ? value : undefined;
  } catch {
    return undefined;
  }
}
function save(value: Preference) {
  try {
    localStorage.setItem(preferenceKey, value);
  } catch {
    // Keep this visit's choice in memory if browser storage is unavailable.
  }
  preference.value = value;
  editing.value = false;
}
function syncPreference(event: StorageEvent) {
  if (event.key === preferenceKey || event.key === null) preference.value = readPreference();
}

function stopTracking() {
  if (!script) return;
  if (preference.value !== "granted")
    browser.clarity?.("consentv2", { ad_Storage: "denied", analytics_Storage: "denied" });
  browser.clarity?.("stop");
  script.remove();
  script = undefined;
  delete browser.clarity;
}
function startTracking() {
  const queue: unknown[][] = [];
  browser.clarity = Object.assign(
    (...args: unknown[]) => {
      queue.push(args);
    },
    { q: queue },
  );
  browser.clarity("consentv2", { ad_Storage: "denied", analytics_Storage: "granted" });
  script = document.createElement("script");
  script.async = true;
  script.referrerPolicy = "origin";
  script.src = "https://www.clarity.ms/tag/" + props.projectId;
  document.head.appendChild(script);
}

onMounted(() => {
  if (!enabled) return;
  preference.value = readPreference();
  removeGuard = router.beforeResolve((to) => {
    if (!canRecord(to)) stopTracking();
  });
  window.addEventListener("storage", syncPreference);
  watch(
    () => preference.value === "granted" && eligible.value,
    (allowed) => {
      if (allowed) startTracking();
      else stopTracking();
    },
    { immediate: true, flush: "sync" },
  );
});
onUnmounted(() => {
  removeGuard?.();
  window.removeEventListener("storage", syncPreference);
  stopTracking();
});
</script>

<template>
  <div v-if="enabled" class="flex justify-center bg-default">
    <section
      v-if="editing || (!preference && eligible)"
      aria-label="Optional analytics"
      :class="{ 'analytics-prompt': !editing }"
      class="fixed inset-x-3 bottom-3 z-50 mx-auto flex max-w-3xl flex-wrap items-center gap-3 rounded-lg border border-uzazure-200 bg-white p-4 text-sm text-slate-900 shadow-lg"
    >
      <div class="min-w-0 flex-1 basis-72">
        <h2 class="font-semibold text-uzazure-900">Help improve eMhare</h2>
        <p>
          Allow Microsoft Clarity to use cookies and record clicks and scrolling across eMhare
          portals? Page text and form entries are masked. You can change your choice in Analytics
          settings.
        </p>
      </div>
      <div class="flex gap-2">
        <button
          type="button"
          class="rounded-md border border-uzazure-800 px-3 py-2 font-semibold text-uzazure-800"
          @click="save('denied')"
        >
          Decline
        </button>
        <button
          type="button"
          class="rounded-md bg-uzazure-800 px-3 py-2 font-semibold text-white"
          @click="save('granted')"
        >
          Allow analytics
        </button>
      </div>
    </section>
    <button
      v-else-if="String(route.meta.layout) !== 'dashboard'"
      type="button"
      class="px-3 py-2 text-sm text-uzazure-800 underline"
      @click="openSettings"
    >
      Analytics settings
    </button>
  </div>
</template>

<style scoped>
/* Keep the form footer usable without making a consent choice on the visitor’s behalf. */
:global(body:has([data-emhare-form-presentation="page"]) .analytics-prompt) {
  display: none;
}
</style>
