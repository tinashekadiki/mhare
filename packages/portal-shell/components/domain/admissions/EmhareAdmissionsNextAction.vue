<script setup lang="ts">
// Author: Tinashe K
import { computed, ref, watch } from "vue";
import type { AdmissionsWorkItemCase } from "../../../types/admissions";

type Action =
  | "reviewDocuments"
  | "reviewQualifications"
  | "verifyAllDetails"
  | "recheckVerification"
  | "RECORD_ACADEMIC_RECOMMENDATION"
  | "RECORD_ADMISSION_DECISION"
  | "UPDATE_OFFER"
  | "GENERATE_OFFER_DOCUMENT"
  | "PUBLISH_AND_SEND"
  | "RETRY_EMAIL";
type Step = { label: string; action?: Action; href?: string; task?: string };
const props = defineProps<{
  item: AdmissionsWorkItemCase;
  busy?: boolean;
  checks: {
    all?: boolean;
    payment?: boolean;
    qualifications?: boolean;
    documents?: boolean;
    pendingDocuments?: boolean;
    pendingQualifications?: boolean;
    preparingLetter?: boolean;
  };
}>();
const emit = defineEmits<{ perform: [action: Action] }>();
const api = useEmhareApi();

function verification(): Step {
  const { checks, item } = props;
  const { application } = item.workspace;
  if (application.status === "DRAFT")
    return { label: "The applicant must complete and submit the application." };
  if (application.paymentClearanceStatus === "UNRATED")
    return { label: "Finance needs an effective exchange rate to clear this payment." };
  if (application.paymentClearanceStatus === "PENDING") {
    const payment = application.payment;
    if (payment?.status !== "PENDING" || !payment.reference || !payment.financePaymentReferenceId)
      return { label: "Awaiting application fee payment or waiver." };
    return {
      label: "Check application fee",
      ...(checks.payment ? { href: "#payment-verification" } : { task: "PAYMENT" }),
    };
  }
  if (checks.all) return { label: "Review and verify details", action: "verifyAllDetails" };
  if (checks.pendingQualifications && checks.qualifications)
    return { label: "Review qualifications", action: "reviewQualifications" };
  if (checks.pendingDocuments)
    return {
      label: "Review documents",
      ...(checks.documents ? { action: "reviewDocuments" } : { task: "DOCUMENTS" }),
    };
  if (checks.pendingQualifications) return { label: "Review qualifications", task: "VERIFICATION" };
  return {
    label: "Recheck verification",
    ...(checks.qualifications ? { action: "recheckVerification" } : { task: "VERIFICATION" }),
  };
}

const step = computed<Step | null>(() => {
  const { item } = props;
  const { workspace, academicReview, offer } = item;
  const { application, workflowProgress } = workspace;
  if (
    ["WITHDRAWN", "REJECTED", "DECLINED", "ACCEPTED", "CONVERTED"].includes(application.status) ||
    ["EXPIRED", "WITHDRAWN", "DECLINED", "ACCEPTED", "CONVERTED"].includes(offer?.status ?? "")
  )
    return null;
  const task = workflowProgress.currentStageCode;
  function staff(label: string, action: Action, assignment = task): Step {
    return item.availableActions.includes(action) ? { label, action } : { label, task: assignment };
  }
  switch (task) {
    case "VERIFICATION":
      return verification();
    case "ACADEMIC_REVIEW":
      if (
        !item.availableActions.includes("RECORD_ACADEMIC_RECOMMENDATION") &&
        item.availableActions.includes("RECORD_ADMISSION_DECISION")
      )
        return { label: "Decide on admission", action: "RECORD_ADMISSION_DECISION" };
      if (!academicReview || academicReview.status === "CANCELLED")
        return { label: "Awaiting automatic routing to the academic unit." };
      return staff(
        academicReview.status === "RETURNED" ? "Revise recommendation" : "Make a recommendation",
        "RECORD_ACADEMIC_RECOMMENDATION",
      );
    case "ADMISSION_DECISION":
      // Other programme choices may still need this faculty's recommendation (ADR-0035).
      if (
        !item.availableActions.includes("RECORD_ADMISSION_DECISION") &&
        item.availableActions.includes("RECORD_ACADEMIC_RECOMMENDATION")
      )
        return { label: "Make a recommendation", action: "RECORD_ACADEMIC_RECOMMENDATION" };
      return staff("Decide on admission", "RECORD_ADMISSION_DECISION");
    case "OFFER":
      if (!offer) return { label: "Admissions is creating the draft offer." };
      if (!offer.offerType || !offer.acceptanceDeadline || !offer.commencementDate)
        return staff("Set offer terms", "UPDATE_OFFER");
      if (props.checks.preparingLetter || item.documentVersions[0]?.status === "REQUESTED")
        return { label: "The offer letter is being prepared." };
      if (!offer.currentDocumentVersionId)
        return staff("Prepare offer letter", "GENERATE_OFFER_DOCUMENT");
      return staff("Review and publish offer", "PUBLISH_AND_SEND");
    case "RESPONSE": {
      const publication = item.publications.find((entry) => entry.current);
      if (publication && ["FAILED", "BOUNCED"].includes(publication.emailStatus))
        return staff("Retry offer email", "RETRY_EMAIL", "OFFER");
      return { label: "The applicant can accept or decline the published offer in the portal." };
    }
    default:
      return null;
  }
});
const lookup = computed(() => {
  const task = step.value?.task;
  if (!task) return "";
  const params = new URLSearchParams({ task });
  if (props.item.workspace.application.researchCase) params.set("research", "true");
  if (task === "ADMISSION_DECISION") {
    const pending = props.item.programmeReviews?.find(
      (programme) => programme.recommendation?.reviewStatus === "PENDING",
    );
    const unit = pending?.review?.recommendationAcademicUnitId;
    if (unit) params.set("unit", unit);
  }
  const review = props.item.academicReview;
  if (task === "ACADEMIC_REVIEW" && review) {
    params.set("unit", review.recommendationAcademicUnitId);
    if (review.status === "CLAIMED" && review.claimedByUserId)
      params.set("claimant", review.claimedByUserId);
  }
  return "/api/core/admissions/action-staff?" + params;
});
const names = ref<string[]>([]);
const notice = ref("");
watch(
  lookup,
  async (path, previous, onCleanup) => {
    names.value = [];
    if (!path) return;
    let active = true;
    onCleanup(() => {
      active = false;
    });
    notice.value = "Finding staff with access…";
    try {
      const result = await api.request<string[]>(path);
      if (!active) return;
      names.value = result.slice(0, 5);
      notice.value = names.value.length ? "" : "Ask Admissions to check staff assignments.";
    } catch {
      if (active) notice.value = "Staff names are unavailable. Contact Admissions.";
    }
  },
  { immediate: true },
);
</script>

<template>
  <div
    v-if="step"
    class="mt-2 rounded-md border border-primary/25 bg-primary/5 p-2.5 text-sm"
    aria-live="polite"
  >
    <p class="mb-1 text-xs font-semibold text-primary">Next step</p>
    <UButton
      v-if="step.action"
      block
      trailing-icon="i-lucide-arrow-right"
      :label="step.label"
      :loading="busy"
      @click="emit('perform', step.action)"
    />
    <a
      v-else-if="step.href"
      :href="step.href"
      class="block rounded-md bg-primary px-3 py-2 text-center font-medium text-inverted hover:underline"
      >{{ step.label }}</a
    >
    <template v-else>
      <p class="font-medium text-highlighted">{{ step.label }}</p>
      <div v-if="step.task" class="mt-2 border-t border-primary/20 pt-2 text-xs">
        <p v-if="notice">{{ notice }}</p>
        <template v-else>
          <p class="font-semibold">Staff who can act</p>
          <ul class="mt-1 list-inside list-disc space-y-1 break-words">
            <li v-for="(name, index) in names" :key="index">{{ name }}</li>
          </ul>
        </template>
      </div>
    </template>
  </div>
</template>
