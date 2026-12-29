<script setup lang="ts">
// Author: Tinashe K
import { ref, nextTick, onMounted, onBeforeUnmount } from "vue";
const props = defineProps<{ applicationId: string; logoDocumentId?: string }>();
const emit = defineEmits<{ confirmed: [] }>();
const api = useEmhareApi();
const { showError } = useEmhareConfirm();
const endpoint =
  "/api/finance/application-payment-references/by-application/" +
  props.applicationId +
  "/zimswitch";
type Checkout = { checkoutId: string; brands: string; integrity: string };
const checkout = ref<Checkout | null>(null);
const checking = ref("");
const busy = ref(false);
const resultUrl = ref("");
let script: HTMLScriptElement | undefined;
let disposed = false;
function reset() {
  script?.remove();
  script = undefined;
  checkout.value = null;
  checking.value = "";
}
onBeforeUnmount(() => {
  disposed = true;
  reset();
});
onMounted(() => {
  const current = new URL(location.href);
  const id = current.searchParams.get("id");
  if (current.searchParams.get("gateway") === "ZIMSWITCH" && id) {
    checking.value = id;
    void check();
  }
  resultUrl.value = current.origin + current.pathname + "?section=PAYMENT&gateway=ZIMSWITCH";
});
async function unavailable() {
  reset();
  await showError("ZimSwitch unavailable", "The secure form could not be loaded. Try again later.");
}
async function start() {
  busy.value = true;
  try {
    const result = await api.request<Checkout>(endpoint, { method: "POST" });
    if (!result.integrity) throw new Error("Invalid checkout");
    checkout.value = result;
    await nextTick();
    if (disposed) return;
    script = document.createElement("script");
    script.integrity = result.integrity;
    script.crossOrigin = "anonymous";
    script.src =
      "https://eu-test.oppwa.com/v1/paymentWidgets.js?checkoutId=" +
      encodeURIComponent(result.checkoutId);
    script.onerror = () => void unavailable();
    document.head.appendChild(script);
  } catch {
    await unavailable();
  } finally {
    busy.value = false;
  }
}
async function check() {
  busy.value = true;
  try {
    const result = await api.request<{ confirmed: boolean }>(
      endpoint + "/check?id=" + encodeURIComponent(checking.value),
      { method: "POST" },
    );
    if (result.confirmed) {
      reset();
      history.replaceState(history.state, "", location.pathname + "?section=PAYMENT");
      emit("confirmed");
    }
  } catch (error) {
    await showError("Payment not confirmed", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
function cancel() {
  if (checking.value)
    history.replaceState(history.state, "", location.pathname + "?section=PAYMENT");
  reset();
}
</script>
<template>
  <section class="space-y-3 rounded-xl border border-default p-5" data-clarity-mask="true">
    <EmharePaymentMethodLogo v-if="logoDocumentId" :document-id="logoDocumentId" name="ZimSwitch" />
    <form
      v-if="checkout"
      :action="resultUrl"
      class="paymentWidgets"
      :data-brands="checkout.brands"
    ></form>
    <p v-if="checking" class="text-sm text-muted">
      ZimSwitch payment has not been confirmed. Check its status before paying again.
    </p>
    <div class="flex flex-wrap gap-3">
      <UButton v-if="checking" :loading="busy" label="Check ZimSwitch payment" @click="check" />
      <UButton
        v-if="checkout || checking"
        :disabled="busy"
        variant="outline"
        color="neutral"
        label="Close"
        @click="cancel"
      />
      <UButton
        v-else
        :loading="busy"
        icon="i-lucide-credit-card"
        label="Pay with ZimSwitch"
        @click="start"
      />
    </div>
  </section>
</template>
