<script setup lang="ts">
// Author: Tinashe K
defineProps<{
  title: string;
  description: string;
}>();
</script>

<template>
  <main class="grid min-h-[75dvh] place-items-center px-4 py-8">
    <section
      class="emhare-panel w-full max-w-md overflow-hidden"
      aria-labelledby="auth-panel-title"
    >
      <header class="flex items-center gap-3 bg-emhare-navy px-5 py-4 text-white">
        <UIcon
          name="i-lucide-shield-check"
          class="size-6 shrink-0 text-uzorange-300"
          aria-hidden="true"
        />
        <h1 id="auth-panel-title" class="text-xl font-semibold">{{ title }}</h1>
      </header>
      <div class="space-y-3 p-5">
        <p class="text-sm leading-relaxed text-muted">{{ description }}</p>
        <slot />
      </div>
    </section>
  </main>
</template>
