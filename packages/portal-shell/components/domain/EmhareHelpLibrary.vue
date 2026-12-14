<script setup lang="ts">
// Author: Tinashe K
import { ref, watch } from "vue";
import type { BusinessHelpTopic } from "../../utils/business-help";
import { prepareIllustratedGuide } from "../../utils/protected-help";

const props = defineProps<{
  audience: "staff" | "applicant" | "student";
  topicId: string;
  portalBase: string;
  asset: string;
  fragment: string;
}>();
const api = useEmhareApi();
const catalogue = ref<BusinessHelpTopic[]>([]);
const illustrations = ref<Record<string, string>>({});
const viewer = ref("");
const loading = ref(true);
const error = ref("");
const retry = ref(0);

watch(
  () => [props.audience, props.asset, props.topicId, retry.value],
  async (_current, _previous, onCleanup) => {
    let active = true;
    const urls: string[] = [];
    onCleanup(() => {
      active = false;
      for (const url of urls) URL.revokeObjectURL(url);
    });
    function objectUrl(blob: Blob) {
      if (!active) throw new Error("Guide navigation changed.");
      const url = URL.createObjectURL(blob);
      urls.push(url);
      return url;
    }
    const prefix = "/api/documents/business-help/" + props.audience + "/";
    const getImage = async (path: string) =>
      objectUrl(await api.request<Blob>(prefix + path, { responseType: "blob" }));
    const getText = (path: string) => api.request<string>(prefix + path, { responseType: "text" });
    loading.value = true;
    error.value = "";
    viewer.value = "";
    illustrations.value = {};
    catalogue.value = [];
    try {
      if (props.asset) {
        if (
          !/^[a-z0-9-]+-guide\/(guide\.(html|pdf)|images\/[a-z0-9-]+\.(png|jpg))$/.test(props.asset)
        )
          throw new Error("Unknown guide file.");
        const file = props.asset;
        if (file.endsWith(".html")) {
          const content = await prepareIllustratedGuide(
            await getText(file),
            file.split("/")[0]!,
            props.portalBase,
            getText,
            getImage,
          );
          viewer.value = objectUrl(content);
        } else {
          const url = await getImage(file);
          if (active) viewer.value = url;
        }
      } else {
        const topics = await api.request<BusinessHelpTopic[]>(prefix + "catalogue.json");
        const topic = topics.find((t) => t.id === props.topicId);
        const files = (topic?.processes ?? []).flatMap((p) =>
          p.illustration ? [p.illustration.file] : [],
        );
        const entries = await Promise.all(
          files.map(async (file) => [file, await getImage("illustrations/" + file)] as const),
        );
        if (active) {
          catalogue.value = topics;
          illustrations.value = Object.fromEntries(entries);
        }
      }
    } catch (problem) {
      if (active) error.value = api.errorMessage(problem, "The guide could not be opened.");
    } finally {
      if (active) loading.value = false;
    }
  },
  { immediate: true },
);
</script>
<template>
  <div v-if="loading" role="status" class="mx-auto max-w-5xl p-6">Opening signed-in help…</div>
  <section
    v-else-if="error"
    class="emhare-panel mx-auto my-5 w-[calc(100%-2rem)] max-w-5xl space-y-3 p-4"
  >
    <h1 class="text-2xl font-bold">Guide unavailable</h1>
    <p role="alert">{{ error }}</p>
    <button type="button" class="rounded border px-3 py-2" @click="retry++">Try again</button>
    <NuxtLink to="/help" class="text-primary underline">All help topics</NuxtLink>
  </section>
  <main v-else-if="asset" class="emhare-panel mx-auto my-4 w-[calc(100%-2rem)] max-w-6xl p-3">
    <NuxtLink to="/help" class="font-semibold text-primary underline">All help topics</NuxtLink>
    <template v-if="asset.endsWith('.pdf')"
      ><h1 class="my-3 text-xl font-bold">Printable guide</h1>
      <a :href="viewer" download="guide.pdf" class="text-primary underline">Download guide PDF</a
      ><iframe :src="viewer" title="Printable guide PDF" class="mt-3 h-[80dvh] w-full border-0"
    /></template>
    <iframe
      v-else-if="asset.endsWith('.html')"
      :src="viewer + fragment"
      title="Step-by-step guide"
      sandbox="allow-same-origin allow-popups allow-popups-to-escape-sandbox allow-top-navigation-by-user-activation allow-downloads"
      referrerpolicy="no-referrer"
      class="mt-3 h-[85dvh] w-full border-0"
    />
    <img v-else :src="viewer" alt="Enlarged guide illustration" class="mt-4 max-w-full" />
  </main>
  <EmhareBusinessHelp
    v-else
    :catalogue="catalogue"
    :illustrations="illustrations"
    :audience="audience"
    :topic-id="topicId"
    :portal-base="portalBase"
  />
</template>
