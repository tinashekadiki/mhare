<script setup lang="ts">
import { mountedPublicPath } from "@emhare/portal-shell/utils/public-path";
import type { PublicCommunicationItem } from "@emhare/portal-shell/types/communications";

const props = defineProps<{
  item: PublicCommunicationItem;
  compact?: boolean;
  fallbackImage?: string;
  fallbackImageAlternativeText?: string;
}>();

const route = computed(() => {
  if (props.item.kind === "LINK" && props.item.externalUrl) return props.item.externalUrl;
  if (props.item.kind === "NEWS") return mountedPublicPath(`/news/${props.item.slug}`);
  if (props.item.kind === "EVENT") return mountedPublicPath(`/events/${props.item.slug}`);
  if (props.item.kind === "CAMPAIGN") return mountedPublicPath(`/campaigns/${props.item.slug}`);
  return mountedPublicPath(`/notices/${props.item.slug}`);
});

const label = computed(() => props.item.kind.replace("_", " ").toLowerCase());
const imageSource = computed(() =>
  props.item.mediaUrl ? mountedPublicPath(props.item.mediaUrl) : props.fallbackImage,
);
const imageAlternativeText = computed(() =>
  props.item.mediaUrl ? props.item.title : (props.fallbackImageAlternativeText ?? ""),
);

function formatDate(value: string) {
  return new Intl.DateTimeFormat("en-ZW", {
    day: "numeric",
    month: "short",
    year: "numeric",
  }).format(new Date(value));
}
</script>

<template>
  <a
    :href="route"
    class="group flex transition-colors focus-visible:outline-2 focus-visible:outline-uzazure-600"
    :class="
      compact
        ? 'items-center gap-4 px-5 py-4 hover:bg-uzazure-50 focus-visible:-outline-offset-2'
        : 'emhare-panel h-full min-h-52 flex-col overflow-hidden hover:border-uzazure-300 focus-visible:outline-offset-3'
    "
  >
    <img
      v-if="imageSource"
      :src="imageSource"
      :alt="imageAlternativeText"
      class="object-cover"
      :class="compact ? 'size-16 shrink-0 rounded' : 'aspect-[16/8] w-full'"
      loading="lazy"
      decoding="async"
    />
    <div class="flex min-w-0 flex-1 flex-col" :class="{ 'p-5': !compact }">
      <div
        class="flex items-center justify-between gap-4 text-[0.68rem] font-extrabold uppercase tracking-[0.16em] text-uzazure-700"
      >
        <span>{{ label }}</span>
        <span class="font-medium normal-case tracking-normal text-slate-500">{{
          formatDate(item.publishFrom)
        }}</span>
      </div>
      <h3
        class="font-bold leading-tight text-slate-950"
        :class="compact ? 'mt-1 text-base group-hover:text-uzazure-700' : 'mt-4 text-xl'"
      >
        {{ item.title }}
      </h3>
      <p
        class="text-sm leading-6 text-slate-600"
        :class="compact ? 'mt-1 line-clamp-2' : 'mt-3 line-clamp-3'"
      >
        {{ item.summary }}
      </p>
      <span
        v-if="!compact"
        class="mt-auto inline-flex items-center gap-2 pt-5 text-sm font-bold text-uzazure-700"
      >
        {{ item.kind === "LINK" ? "Open service" : "Read more" }}
        <UIcon
          :name="item.kind === 'LINK' ? 'i-lucide-external-link' : 'i-lucide-arrow-right'"
          class="size-4 transition group-hover:translate-x-1"
        />
      </span>
    </div>
    <UIcon v-if="compact" name="i-lucide-chevron-right" class="size-5 shrink-0 text-uzazure-700" />
  </a>
</template>
