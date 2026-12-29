<script setup lang="ts">
// Author: Tinashe K
import { ref } from "vue";
import type { AdmissionsPaymentSummary } from "../../../types/admissions";
import type { UploadedDocumentSummary } from "../../../types/documents";
import {
  applicationPaymentPath,
  checkEcoCashPayment,
  type FeeReference,
  type MobileAttempt,
} from "../../../utils/application-payment";
import { requestRegisterPage } from "../../../utils/register-page";
import EmhareEvidencePreview from "../admissions/EmhareEvidencePreview.vue";
import EmhareBankPaymentForm from "./EmhareBankPaymentForm.vue";

const props = defineProps<{
  applicationId: string;
  applicantName: string;
  payment: AdmissionsPaymentSummary;
}>();
const emit = defineEmits<{ refresh: [] }>();
const api = useEmhareApi();
const { showError } = useEmhareConfirm();
const busy = ref(false);
const open = ref(false);
const fee = ref<FeeReference>();
const proof = ref<UploadedDocumentSummary>();
const proofCount = ref(0);
const proofPage = ref(1);
const proofError = ref(false);
const loadingProof = ref(false);
const attempt = ref<MobileAttempt>();
const mobileMessage = ref("");
const outcome = ref("");

async function loadProof(page: number) {
  loadingProof.value = true;
  proofError.value = false;
  proof.value = undefined;
  try {
    const result = await requestRegisterPage<UploadedDocumentSummary>(
      api,
      "/api/documents/uploads",
      {
        size: 1,
        page: page - 1,
        ownerType: "FINANCE_RECORD",
        ownerId: props.payment.financePaymentReferenceId,
        documentTypeCode: "PROOF_OF_PAYMENT",
        sort: "uploadedAt",
        direction: "desc",
      },
    );
    proof.value = result.items[0];
    proofCount.value = result.totalElements;
    proofPage.value = page;
  } catch {
    proofError.value = true;
  } finally {
    loadingProof.value = false;
  }
}

async function loadAttempt(reference: string) {
  attempt.value = undefined;
  mobileMessage.value = "";
  try {
    const result = await requestRegisterPage<MobileAttempt>(
      api,
      applicationPaymentPath + "/ecocash-reconciliation",
      { "filter.reference": reference },
    );
    // The register uses substring search. Only a numeric retry suffix belongs to this fee.
    attempt.value = result.items.find(
      (item) => item.reference.replace(/\/\d+$/, "") === reference || item.reference === reference,
    );
  } catch {
    mobileMessage.value = "EcoCash attempts could not be loaded.";
  }
}

function refreshPayment(payment?: FeeReference) {
  open.value = false;
  outcome.value =
    payment?.ratingStatus === "UNRATED"
      ? "Payment recorded. Awaiting an effective exchange rate."
      : "Finance confirmed payment. Refresh the case to check Admissions clearance.";
  emit("refresh");
}

async function verifyPayment() {
  busy.value = true;
  try {
    const { reference, financePaymentReferenceId } = props.payment;
    const current = await api.request<FeeReference>(
      applicationPaymentPath + "/lookup?reference=" + encodeURIComponent(reference),
    );
    if (
      current.applicationId !== props.applicationId ||
      current.id !== financePaymentReferenceId ||
      current.reference !== reference
    )
      throw new Error("The Finance reference does not match this application. Refresh the case.");
    if (current.status === "PAID") return refreshPayment(current);
    if (current.status !== "PENDING") throw new Error("This payment reference is closed.");
    fee.value = current;
    await Promise.all([loadProof(1), loadAttempt(reference)]);
    open.value = true;
  } catch (error) {
    await showError("Cannot verify payment", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}

async function checkMobilePayment(mobile: MobileAttempt) {
  busy.value = true;
  try {
    const state = await checkEcoCashPayment(api.request, mobile.id);
    if (state === "confirmed") return refreshPayment();
    mobileMessage.value = "EcoCash · " + state;
    if (state === "failed") attempt.value = undefined;
  } catch (error) {
    await showError("EcoCash check failed", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <span v-if="outcome" role="status" class="text-xs text-muted">{{ outcome }}</span>
  <UButton
    v-else
    label="Verify payment"
    size="xs"
    variant="soft"
    icon="i-lucide-badge-check"
    :loading="busy && !open"
    @click="verifyPayment"
  />
  <UModal
    v-if="fee && open"
    v-model:open="open"
    title="Verify payment"
    :description="applicantName + ' · ' + fee.currencyCode + ' ' + fee.amountDue"
    :dismissible="!busy && !loadingProof"
    :close="!busy && !loadingProof"
  >
    <template #body>
      <div class="space-y-4">
        <section class="space-y-2 text-sm">
          <h3 class="font-semibold">Proof of payment</h3>
          <p v-if="loadingProof" role="status">Loading proof of payment…</p>
          <p v-else-if="proofError" role="alert">Proof of payment could not be loaded.</p>
          <template v-else-if="proof">
            <p class="break-all">{{ proof.originalFileName }} · {{ proof.verificationStatus }}</p>
            <EmhareEvidencePreview :document-id="proof.id" label="Proof of payment" />
          </template>
          <p v-else class="text-muted">No proof of payment is visible for this application.</p>
          <UPagination
            v-if="proofCount > 1"
            :page="proofPage"
            :total="proofCount"
            :items-per-page="1"
            :disabled="loadingProof"
            @update:page="loadProof"
          />
        </section>
        <section
          v-if="attempt || mobileMessage"
          class="space-y-2 border-t border-muted pt-3 text-sm"
        >
          <div v-if="attempt" class="flex flex-wrap items-center justify-between gap-2">
            <span>EcoCash · mobile ending {{ attempt.phoneEnding }}</span>
            <UButton
              label="Check with EcoCash"
              size="sm"
              variant="outline"
              :disabled="busy"
              @click="checkMobilePayment(attempt)"
            />
          </div>
          <p v-if="mobileMessage" role="status">{{ mobileMessage }}</p>
        </section>
        <EmhareBankPaymentForm
          v-model:busy="busy"
          :fee="fee"
          :applicant-name="applicantName"
          class="border-t border-muted pt-3"
          @confirmed="refreshPayment"
        />
      </div>
    </template>
  </UModal>
</template>
