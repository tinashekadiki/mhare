<script setup lang="ts">
// Author: Tinashe K
import { onBeforeUnmount, onMounted, ref } from "vue";
import { assignedPortal } from "../../utils/portal-access";

definePageMeta({ public: true });
const auth = useEmhareAuth();
const messages = {
  checking: ["Checking portal access", "Checking your current role assignments."],
  pending: [
    "Role approval pending",
    "Your portal will open automatically once your role is approved and active.",
  ],
  denied: ["No portal access", "Contact the university to check your role assignment."],
  expired: ["Session ended", "Sign in again to check your access."],
  failed: ["Could not check access", "Try again when your connection is available."],
} as const;
const status = ref<keyof typeof messages>("checking");
const checking = ref(false);
let interval: number;
let closed = false;
async function checkAccess() {
  if (checking.value) return;
  checking.value = true;
  try {
    const profile = (await auth.loadUser()) && (await auth.syncCoreUser());
    if (closed) return;
    if (!profile) status.value = "expired";
    else if (assignedPortal(profile.portalAccess)) auth.redirectToAssignedPortal();
    else status.value = profile.portalApprovalPending ? "pending" : "denied";
  } catch {
    status.value = "failed";
  } finally {
    checking.value = false;
  }
}
onMounted(() => {
  void checkAccess();
  interval = window.setInterval(() => {
    if (!document.hidden && ["pending", "failed"].includes(status.value)) void checkAccess();
  }, 15000);
});
onBeforeUnmount(() => {
  closed = true;
  window.clearInterval(interval);
});
</script>
<template>
  <EmhareAuthPanel
    :title="messages[status][0]"
    :description="messages[status][1]"
    aria-live="polite"
  >
    <UButton v-if="status === 'expired'" @click="auth.login()">Sign in</UButton>
    <div v-else class="flex gap-2">
      <UButton icon="i-lucide-refresh-cw" :loading="checking" @click="checkAccess"
        >Check again</UButton
      >
      <UButton color="neutral" variant="outline" @click="auth.logout()">Logout</UButton>
    </div>
  </EmhareAuthPanel>
</template>
