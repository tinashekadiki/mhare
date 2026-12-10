<script setup lang="ts">
// Author: Tinashe K
import { computed, ref } from "vue";
import type { BusinessHelpTopic } from "../../utils/business-help";

const props = defineProps<{
  catalogue: BusinessHelpTopic[];
  illustrations: Record<string, string>;
  audience: "applicant" | "student" | "staff";
  topicId: string;
  portalBase: string;
}>();
const query = ref("");
const topics = computed(() =>
  props.catalogue.filter(
    (topic) => props.audience === "staff" || topic.audience === props.audience,
  ),
);
const topic = computed(() => topics.value.find((item) => item.id === props.topicId));
const words = computed(() => query.value.trim().toLowerCase().split(/\s+/).filter(Boolean));
const results = computed(() =>
  topics.value.flatMap((area) =>
    area.processes
      .filter((process) => {
        const text = [area.title, area.owner, process.title, ...process.steps, process.outcome]
          .join(" ")
          .toLowerCase();
        return words.value.every((word) => text.includes(word));
      })
      .map((process) => ({ area, process })),
  ),
);
</script>

<template>
  <main class="mx-auto w-full max-w-5xl space-y-7 px-4 py-8 text-slate-900 sm:px-8">
    <nav
      aria-label="Help navigation"
      class="flex flex-wrap items-center gap-4 text-sm font-semibold text-uzazure-800"
    >
      <NuxtLink to="/" class="underline">Portal home</NuxtLink>
      <NuxtLink v-if="topicId" to="/help" class="underline">All help topics</NuxtLink>
    </nav>
    <template v-if="!topicId">
      <header class="space-y-3 border-l-4 border-uzorange-500 pl-4">
        <p class="text-sm font-semibold text-uzazure-800">University of Zimbabwe · eMhare</p>
        <h1 class="text-3xl font-bold tracking-tight text-uzazure-900">Business process help</h1>
        <p>Find the steps for a task and check how to tell when it is complete.</p>
      </header>
      <div class="space-y-2">
        <label for="business-help-search" class="block font-semibold">Search processes</label>
        <div class="flex gap-2">
          <input
            id="business-help-search"
            v-model="query"
            type="search"
            placeholder="Search by task or business topic"
            class="min-w-0 flex-1 rounded-md border border-slate-400 bg-white px-3 py-2 focus-visible:outline-2 focus-visible:outline-uzazure-700"
          />
          <button
            v-if="words.length"
            type="button"
            class="rounded border border-slate-300 px-3 text-uzazure-800"
            @click="query = ''"
          >
            Clear search
          </button>
        </div>
      </div>
      <section v-if="words.length" aria-label="Search results">
        <p role="status" class="mb-3 text-sm">
          {{
            results.length
              ? results.length + " matching processes"
              : "No matching processes. Try a shorter name or clear the search to browse topics."
          }}
        </p>
        <ul class="divide-y divide-slate-200">
          <li v-for="{ area, process } in results" :key="area.id + '/' + process.id" class="py-3">
            <NuxtLink
              :to="'/help?topic=' + area.id + '#' + process.id"
              class="font-semibold text-uzazure-800 underline"
              >{{ process.title }}</NuxtLink
            >
            <p class="text-sm text-slate-600">{{ area.title }}</p>
          </li>
        </ul>
      </section>
      <section v-else aria-label="Business topics" class="grid gap-3 sm:grid-cols-2">
        <article
          v-for="area in topics"
          :key="area.id"
          data-help-topic
          class="rounded-lg border border-slate-200 bg-white p-4"
        >
          <h2>
            <NuxtLink
              :to="'/help?topic=' + area.id"
              class="text-lg font-semibold text-uzazure-800 underline"
              >{{ area.title }}</NuxtLink
            >
          </h2>
          <p class="mt-1 text-sm text-slate-700">{{ area.summary }}</p>
          <p class="mt-2 text-xs text-slate-600">
            {{ area.processes.length }} processes · {{ area.owner }}
          </p>
        </article>
      </section>
    </template>
    <template v-else-if="topic">
      <header class="space-y-2 border-l-4 border-uzorange-500 pl-4">
        <p class="text-sm font-semibold text-uzazure-800">Business process help</p>
        <h1 class="text-3xl font-bold tracking-tight text-uzazure-900">{{ topic.title }}</h1>
        <p>{{ topic.summary }}</p>
        <p class="text-sm text-slate-600">
          Responsible team · {{ topic.owner }}<br />Content last checked ·
          <time :datetime="topic.reviewedOn">{{ topic.reviewedOn }}</time>
        </p>
      </header>
      <nav
        id="process-list"
        aria-label="Processes in this topic"
        class="rounded-lg border border-slate-200 p-4"
      >
        <h2 class="font-bold">On this page</h2>
        <ul class="mt-2 space-y-2">
          <li v-for="process in topic.processes" :key="process.id">
            <a :href="'#' + process.id" class="text-uzazure-800 underline">{{ process.title }}</a>
          </li>
        </ul>
      </nav>
      <section v-if="topic.guides.length" aria-label="Step-by-step guides">
        <h2 class="text-xl font-bold">Step-by-step guides</h2>
        <ul class="mt-2 space-y-2">
          <li v-for="guide in topic.guides" :key="guide.path">
            <NuxtLink :to="'/help?asset=' + guide.path" class="text-uzazure-800 underline">{{
              guide.title
            }}</NuxtLink>
          </li>
        </ul>
      </section>
      <article
        v-for="(process, index) in topic.processes"
        :id="process.id"
        :key="process.id"
        tabindex="-1"
        class="scroll-mt-6 space-y-3 border-t border-slate-200 pt-5"
      >
        <h2 class="text-xl font-bold text-uzazure-900">{{ process.title }}</h2>
        <ol class="list-decimal space-y-1.5 pl-6">
          <li v-for="step in process.steps" :key="step">{{ step }}</li>
        </ol>
        <figure
          v-if="process.illustration"
          class="max-w-2xl space-y-2 rounded-lg border border-slate-200 p-3"
        >
          <a
            :href="illustrations[process.illustration.file]"
            target="_blank"
            rel="noopener"
            :aria-label="'Enlarge image for ' + process.title"
            ><img
              :src="illustrations[process.illustration.file]"
              :alt="process.illustration.alt"
              class="max-h-80 max-w-full object-contain object-left"
          /></a>
          <figcaption class="text-sm text-slate-600">{{ process.illustration.caption }}</figcaption>
        </figure>
        <p><strong>Check the result.</strong> {{ process.outcome }}</p>
        <NuxtLink
          v-if="process.path && audience === topic.audience"
          :to="process.path"
          class="inline-block font-semibold text-uzazure-800 underline"
          >Open workspace<span class="sr-only"> for {{ process.title }}</span></NuxtLink
        >
        <nav
          aria-label="Article navigation"
          class="flex flex-wrap gap-4 text-sm text-uzazure-800 underline"
        >
          <a v-if="index > 0" :href="'#' + topic.processes[index - 1]!.id">Previous process</a>
          <a href="#process-list">Back to contents</a>
          <a v-if="index + 1 < topic.processes.length" :href="'#' + topic.processes[index + 1]!.id"
            >Next process</a
          >
        </nav>
      </article>
      <aside class="rounded-lg border border-slate-200 bg-slate-50 p-4">
        <h2 class="font-bold">If you are blocked</h2>
        <p class="mt-1">{{ topic.troubleshooting }}</p>
      </aside>
    </template>
    <section v-else>
      <h1 class="text-2xl font-bold">This topic is unavailable in this portal</h1>
      <p class="mt-2">Open All help topics to find the guidance for your portal.</p>
    </section>
  </main>
</template>
