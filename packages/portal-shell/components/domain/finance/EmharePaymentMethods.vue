<script setup lang="ts">
// Author: Tinashe K
import { onMounted, ref } from "vue";
import { paymentMethodNames, type PaymentMethodCode } from "../../../utils/payment-methods";

type PaymentMethod = {
  code: PaymentMethodCode;
  currencies: string[];
  logoDocumentId: string | null;
};
const api = useEmhareApi();
const methods = ref<PaymentMethod[]>([]);
const loading = ref(false);
const failed = ref(false);

async function loadMethods() {
  loading.value = true;
  failed.value = false;
  try {
    methods.value = await api.request<PaymentMethod[]>("/api/finance/payment-methods");
  } catch {
    failed.value = true;
  } finally {
    loading.value = false;
  }
}
onMounted(loadMethods);
</script>

<template>
  <section aria-labelledby="payment-methods-heading" class="emhare-panel">
    <header
      class="flex flex-wrap items-center justify-between gap-2 border-b border-muted px-4 py-2.5"
    >
      <h2 id="payment-methods-heading" class="font-semibold text-highlighted">
        Online payment methods
      </h2>
      <UButton
        label="Refresh"
        aria-label="Refresh payment methods"
        icon="i-lucide-refresh-cw"
        variant="outline"
        color="neutral"
        :loading="loading"
        @click="loadMethods"
      />
    </header>
    <p v-if="loading" class="p-4 text-sm text-muted" role="status">Loading payment methods…</p>
    <p v-else-if="failed" class="p-4 text-sm text-error" role="alert">
      Payment methods could not be loaded. Please refresh.
    </p>
    <p v-else-if="!methods.length" class="p-4 text-sm text-muted">
      No online payment methods are currently available.
    </p>
    <ul v-else class="divide-y divide-muted">
      <li
        v-for="method in methods"
        :key="method.code"
        class="flex flex-wrap items-center gap-3 px-4 py-3 text-sm"
      >
        <EmharePaymentMethodLogo
          v-if="method.logoDocumentId"
          :document-id="method.logoDocumentId"
          :name="paymentMethodNames[method.code]"
        />
        <span class="font-medium">{{ paymentMethodNames[method.code] }}</span>
        <span class="ml-auto text-muted">{{ method.currencies.join(" · ") }}</span>
      </li>
    </ul>
  </section>
</template>
