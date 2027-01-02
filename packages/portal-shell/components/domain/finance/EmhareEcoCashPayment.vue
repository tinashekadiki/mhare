<script setup lang="ts">
import { phoneNumber, zimbabweMobile } from "../../../utils/phone-number";
// Author: Tinashe K
import { onBeforeUnmount, onMounted } from "vue";
import type { EcoCashPaymentStatus } from "../../../types/finance";
const props = defineProps<{
  applicationId: string;
  initialStatus: EcoCashPaymentStatus;
  amountLabel: string;
  logoDocumentId?: string;
}>();
const emit = defineEmits<{ confirmed: [] }>();
const api = useEmhareApi();
const { confirmAction, showError } = useEmhareConfirm();
const status = ref(props.initialStatus);
const mobile = ref("");
const requestId = ref("");
const busy = ref(false);
const remaining = ref(0);
const processing = ref(false);
const timedOut = computed(() => status.value.state === "TIMEOUT" && !processing.value);
const canPay = computed(
  () =>
    !processing.value &&
    status.value.available &&
    (!status.value.state ||
      status.value.state === "FAILED" ||
      (timedOut.value && !!status.value.attemptId)),
);
const path =
  "/api/finance/application-payment-references/by-application/" + props.applicationId + "/ecocash";
const promptMillis = 70_000;
let interval: ReturnType<typeof setInterval> | undefined;
let deadline = 0;
let nextCheck = 0;
let active = true;
function stopTimer() {
  clearInterval(interval);
  processing.value = false;
}
function tick() {
  const now = Date.now();
  remaining.value = Math.max(0, Math.ceil((deadline - now) / 1000));
  if (remaining.value === 0) {
    stopTimer();
    status.value = { ...status.value, state: "TIMEOUT", remainingMillis: 0 };
    return;
  }
  if (now >= nextCheck && !busy.value) {
    nextCheck = Math.min(now + 5000, remaining.value > 5 ? deadline - 5000 : deadline);
    void submit(true, true);
  }
}
function beginTimer(millis = promptMillis) {
  stopTimer();
  deadline = Date.now() + millis;
  nextCheck = Date.now() + Math.min(2000, Math.max(0, millis - 5000));
  processing.value = true;
  interval = setInterval(tick, 250);
  tick();
}
function syncStatus(current: EcoCashPaymentStatus) {
  const previous = status.value;
  status.value = current;
  if (current.state === "PENDING") {
    if (
      !processing.value &&
      previous.state === "TIMEOUT" &&
      previous.attemptId === current.attemptId
    ) {
      status.value = { ...current, state: "TIMEOUT" };
      return;
    }
    if (!processing.value || (previous.attemptId && previous.attemptId !== current.attemptId)) {
      beginTimer(current.remainingMillis);
    } else if (current.remainingMillis != null) {
      deadline = Math.min(deadline, Date.now() + current.remainingMillis);
      tick();
    }
  } else stopTimer();
}
onMounted(() => syncStatus(props.initialStatus));
watch(() => props.initialStatus, syncStatus);
onBeforeUnmount(() => {
  active = false;
  stopTimer();
});

async function submit(check: boolean, background = false) {
  if (busy.value || (!check && !zimbabweMobile(mobile.value))) return;
  busy.value = true;
  const retryOf = !check && timedOut.value ? status.value.attemptId : undefined;
  try {
    if (retryOf) {
      const accepted = await confirmAction({
        title: "Retry EcoCash payment?",
        text:
          "The previous payment could still go through. Check your wallet first. You could be charged twice if you approve both prompts. We will check EcoCash again before sending a new request for " +
          props.amountLabel +
          ".",
        icon: "warning",
        confirmButtonText: "Check and retry",
      });
      if (!accepted || !active) return;
    }
    if (!check) {
      if (!requestId.value) requestId.value = crypto.randomUUID();
      beginTimer();
    }
    const current = await api.request<EcoCashPaymentStatus>(
      check ? path + "/check" : path,
      check
        ? { method: "POST" }
        : {
            method: "POST",
            body: {
              requestId: requestId.value,
              mobileNumber: phoneNumber(mobile.value)!.number,
              ...(retryOf ? { retryOf } : {}),
            },
          },
    );
    if (!active) return;
    if (!check) requestId.value = "";
    syncStatus(current);
    if (current.state === "CONFIRMED" || current.state === "PAID_ELSEWHERE") emit("confirmed");
  } catch (error) {
    if (!check) stopTimer();
    if (!background && active)
      await showError("EcoCash request could not be completed", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <section
    class="space-y-3 rounded-lg border border-default bg-default p-5"
    aria-label="EcoCash payment"
  >
    <div class="flex items-center gap-3">
      <EmharePaymentMethodLogo v-if="logoDocumentId" :document-id="logoDocumentId" name="EcoCash" />
      <h2 class="text-lg font-semibold">Pay with EcoCash</h2>
    </div>
    <div v-if="processing" class="flex items-center gap-3 rounded-md bg-primary/5 p-3">
      <span
        v-if="remaining > 65 || remaining <= 5"
        class="size-5 shrink-0 animate-spin rounded-full border-2 border-primary border-r-transparent"
        aria-hidden="true"
      />
      <span
        v-else
        role="timer"
        class="min-w-12 text-center text-xl font-semibold tabular-nums text-primary"
        >{{ remaining - 5 }}s</span
      >
      <div>
        <p role="status" class="font-medium">
          {{
            remaining > 65
              ? "Checking EcoCash…"
              : remaining > 5
                ? "Approve the payment on your phone"
                : "Final check with EcoCash…"
          }}
        </p>
        <p class="text-sm text-muted">
          Checking automatically<span v-if="status.phoneEnding">
            for the number ending in {{ status.phoneEnding }}</span
          >. Do not pay again.
        </p>
      </div>
    </div>
    <p v-else-if="timedOut" role="status" class="text-sm">
      <strong>TIMEOUT</strong> · EcoCash has not confirmed the payment. Check your wallet before
      trying again. If you were debited, contact Finance.
    </p>
    <p v-else-if="status.state === 'RECONCILIATION_REQUIRED'">
      Finance needs to reconcile this payment. You can check its status again.
    </p>
    <p v-else-if="status.state === 'PAID_ELSEWHERE'">
      This fee was paid by another method. Do not approve the EcoCash prompt. If you were debited,
      contact Finance.
    </p>
    <p v-else-if="status.state === 'CONFIRMED'">Finance has confirmed your payment.</p>
    <p v-else-if="status.state === 'FAILED'">EcoCash declined the payment. You can try again.</p>
    <UButton
      v-if="status.state === 'PENDING' || timedOut || status.state === 'RECONCILIATION_REQUIRED'"
      label="Check EcoCash payment"
      variant="outline"
      :loading="busy"
      @click="submit(true)"
    />
    <form v-if="canPay" class="flex flex-wrap items-end gap-3" @submit.prevent="submit(false)">
      <EmhareFormField
        v-model="mobile"
        label="EcoCash mobile number"
        type="phone"
        zimbabwe-mobile-only
        required
      />
      <UButton
        type="submit"
        :label="(timedOut ? 'Retry ' : 'Pay ') + amountLabel + ' with EcoCash'"
        :disabled="!zimbabweMobile(mobile)"
        :loading="busy"
      />
    </form>
  </section>
</template>
