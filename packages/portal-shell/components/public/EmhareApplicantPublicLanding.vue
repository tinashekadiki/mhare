<script setup lang="ts">
// Author: Tinashe K
import EmhareGatewayLayout from "./EmhareGatewayLayout.vue";
defineEmits<{ "create-account": []; "sign-in": [] }>();
const applicationGuideUrl = useRuntimeConfig().app.baseURL + "guides/how-to-apply-to-uz.pdf";
</script>
<template>
  <EmhareGatewayLayout applicant @sign-in="$emit('sign-in')">
    <template #heading>Apply to the <br />University of Zimbabwe</template>
    <template #description>
      New to eMhare? Create an account to apply. Already registered? Sign in to start, resume or
      track an application.
    </template>
    <template #actions>
      <div class="actions">
        <button
          type="button"
          data-testid="create-applicant-account"
          @click="$emit('create-account')"
        >
          Create account
        </button>
        <button type="button" data-testid="applicant-sign-in" @click="$emit('sign-in')">
          Sign in
        </button>
      </div>
    </template>
    <div class="guidance">
      <section id="how-to-apply" aria-labelledby="application-process-heading">
        <h2 id="application-process-heading">How to apply</h2>
        <ol>
          <li>Register or sign in to eMhare.</li>
          <li>Choose an intake and rank your programmes.</li>
          <li>Upload your documents and any required proof of payment.</li>
          <li>Check your details and submit your application.</li>
        </ol>
        <a :href="applicationGuideUrl" download="How to Apply to UZ.pdf">
          <UIcon name="i-lucide-download" class="size-5 shrink-0" aria-hidden="true" />Download
          application guide (PDF)
        </a>
      </section>
      <section id="before-you-apply" aria-labelledby="preparation-heading">
        <h2 id="preparation-heading">Before you apply</h2>
        <div id="questions">
          <details open>
            <summary>What do I need?</summary>
            <p>
              An email address you can access, a clear copy of your identity document and your
              academic results. Upload PDF, JPEG or PNG files up to 10 MB each.
            </p>
          </details>
          <details>
            <summary>Do I need to pay an application fee?</summary>
            <p>
              Your application shows whether a fee applies. If you pay by bank, upload your receipt
              before submitting. Admissions needs confirmed payment or an authorised waiver before
              reviewing a fee-paying application.
            </p>
          </details>
          <details>
            <summary>Can I finish later?</summary>
            <p>
              Yes. Sign in with the same account to continue your draft. Submit it when you are
              ready for review.
            </p>
          </details>
          <details>
            <summary>Where can I see my decision?</summary>
            <p>
              Sign in to check your application status. Once an offer is published, you can read the
              letter and accept or decline it in your account.
            </p>
          </details>
        </div>
      </section>
    </div>
  </EmhareGatewayLayout>
</template>
<style scoped>
.actions {
  display: flex;
  gap: 12px;
  margin-top: 22px;
}
button {
  padding: 10px 20px;
  min-height: 46px;
  border: 2px solid var(--navy);
  border-radius: 6px;
  font-weight: 600;
  background: var(--navy);
  color: white;
  cursor: pointer;
}
button + button {
  color: var(--navy);
  background: white;
}
button:hover {
  color: white;
  background: #123d8e;
}
button:focus-visible,
a:focus-visible,
summary:focus-visible {
  outline: 3px solid var(--navy);
  outline-offset: 3px;
}
.guidance {
  display: grid;
  grid-template-columns: 1.16fr 1fr;
  gap: clamp(24px, 3vw, 48px);
  width: min(100% - 48px, 1296px);
  margin: auto;
  padding-block: clamp(24px, 4vw, 56px);
  color: var(--muted);
}
section {
  padding: clamp(20px, 3vw, 40px);
  background: white;
  box-shadow: 0 2px 5px #00000015;
  border-radius: 6px;
  scroll-margin-top: 100px;
}
h2 {
  font-size: clamp(22px, 2.4vw, 27px);
  line-height: 1.25;
  font-weight: bold;
  color: var(--navy);
  margin-bottom: 20px;
  letter-spacing: -0.02em;
}
ol {
  counter-reset: step;
}
li {
  display: flex;
  gap: 16px;
  align-items: baseline;
  counter-increment: step;
  padding: 12px 0;
}
li::before {
  content: counter(step, decimal-leading-zero);
  color: var(--navy);
  font-weight: bold;
  flex: none;
}
a {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  gap: 8px;
  color: var(--navy);
  font-weight: 600;
  margin-top: 10px;
}
a:hover,
summary:hover {
  text-decoration: underline;
}
li,
details {
  border-top: 1px solid #dce1e5;
}
summary {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 52px;
  padding: 12px 0;
  gap: 12px;
  font-weight: 600;
  cursor: pointer;
  list-style: none;
}
summary::-webkit-details-marker {
  display: none;
}
summary::after {
  content: "+";
  color: var(--navy);
  font: 24px/1 Arial;
}
details[open] summary::after {
  content: "−";
}
details p {
  padding: 6px 12px 16px 0;
}
@media (max-width: 800px) {
  .guidance {
    grid-template-columns: 1fr;
    width: calc(100% - 32px);
    gap: 16px;
  }
}
@media (max-width: 510px) {
  button {
    flex: auto;
    padding-inline: 10px;
  }
}
</style>
