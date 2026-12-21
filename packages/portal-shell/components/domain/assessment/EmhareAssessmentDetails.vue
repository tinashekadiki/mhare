<!-- Author: Tinashe K -->
<script setup lang="ts">
import { ref, onUnmounted } from "vue";
import EmhareCollectionControls from "../../tables/EmhareCollectionControls.vue";
import {
  collectionQuery,
  collectionParams,
  requestRegisterPage,
  type CollectionQuery,
} from "../../../utils/register-page";

const props = defineProps<{
  parentId: string;
  resource: string;
  label: string;
  fields: Record<string, string>;
  statuses?: string[];
  sort: string;
  descending?: boolean;
}>();
const api = useEmhareApi();
const query = ref({ ...collectionQuery(props.sort), direction: props.descending ? "desc" : "asc" });
const expanded = ref(false);
const page = ref<{ items: any[]; totalElements: number }>();
const errorMessage = ref("");
const loading = ref(false);
let revision = 0;
onUnmounted(() => {
  revision++;
});
async function load(criteria: CollectionQuery) {
  const ticket = ++revision;
  query.value = criteria;
  loading.value = true;
  errorMessage.value = "";
  try {
    const result = await requestRegisterPage(api, props.resource, {
      ...collectionParams(criteria),
      parentId: props.parentId,
    });
    if (ticket === revision) page.value = result;
  } catch (error) {
    if (ticket === revision) errorMessage.value = api.errorMessage(error);
  } finally {
    if (ticket === revision) loading.value = false;
  }
}
function toggle() {
  expanded.value = !expanded.value;
  if (expanded.value) void load(query.value);
  else revision++;
}
</script>
<template>
  <section class="mt-2">
    <UButton
      color="neutral"
      variant="ghost"
      :aria-expanded="expanded"
      :icon="expanded ? 'i-lucide-chevron-down' : 'i-lucide-chevron-right'"
      :label="(expanded ? 'Hide ' : 'View ') + label"
      @click="toggle"
    />
    <div v-if="expanded">
      <EmhareCollectionControls
        :query="query"
        :fields="fields"
        :statuses="statuses ?? []"
        :label="label"
        :total="page?.totalElements ?? 0"
        @change="load"
      />
      <p v-if="errorMessage" class="text-error text-sm" role="alert">
        {{ errorMessage }} <UButton label="Retry" variant="link" @click="load(query)" />
      </p>
      <USkeleton v-else-if="loading" class="h-10 w-full" />
      <slot v-else-if="page?.items.length" :items="page.items" />
      <p v-else class="text-muted text-sm">No matching {{ label }}.</p>
    </div>
  </section>
</template>
