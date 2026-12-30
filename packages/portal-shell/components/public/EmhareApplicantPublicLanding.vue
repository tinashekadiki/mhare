<script setup lang="ts">
// Author: Tinashe K
import EmharePortalDestinationCard from "./EmharePortalDestinationCard.vue";

defineEmits<{
  "create-account": [];
  "sign-in": [];
}>();
const applicationGuideUrl = useRuntimeConfig().app.baseURL + "guides/how-to-apply-to-uz.pdf";
</script>

<template>
  <main class="bg-emhare-canvas text-emhare-ink">
    <section id="admissions" class="bg-emhare-navy text-white" aria-labelledby="admissions-heading">
      <div class="mx-auto max-w-7xl px-5 py-7 sm:px-8 sm:py-8">
        <h1 id="admissions-heading" class="sr-only">University of Zimbabwe admissions</h1>
        <div class="grid gap-4 md:grid-cols-2">
          <EmharePortalDestinationCard
            data-testid="applicant-sign-in"
            title="Continue Application"
            aria-label="Continue Application"
            icon="i-lucide-folder-open"
            action-label="Sign in to resume a draft or check your status"
            @click="$emit('sign-in')"
          />
          <EmharePortalDestinationCard
            data-testid="create-applicant-account"
            title="Start a new Application"
            aria-label="Start a new Application"
            icon="i-lucide-file-plus-2"
            action-label="Create an eMhare account to apply"
            @click="$emit('create-account')"
          />
        </div>
      </div>
    </section>

    <div
      class="mx-auto grid max-w-7xl gap-8 px-5 py-7 sm:px-8 sm:py-8 lg:grid-cols-[minmax(0,1fr)_23rem] lg:gap-16"
    >
      <section id="how-to-apply" aria-labelledby="application-process-heading">
        <h2
          id="application-process-heading"
          class="text-2xl font-semibold tracking-tight text-emhare-navy"
        >
          How to apply
        </h2>
        <a
          :href="applicationGuideUrl"
          download="How to Apply to UZ.pdf"
          class="mt-3 inline-flex min-h-11 items-center gap-2 rounded-md border border-uzazure-200 bg-white px-4 py-2 text-sm font-bold text-uzazure-800 hover:bg-uzazure-50 focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-uzazure-700"
        >
          <UIcon name="i-lucide-download" class="size-5 shrink-0" aria-hidden="true" />
          Download application guide (PDF)
        </a>
        <ol class="mt-6 divide-y divide-slate-200 border-t border-slate-200">
          <li class="grid grid-cols-[2rem_1fr] gap-4 py-5">
            <span class="text-lg font-semibold tabular-nums text-uzazure-700" aria-hidden="true"
              >01</span
            >
            <div>
              <h3 class="font-bold">Register or sign in</h3>
              <p class="mt-1 text-sm leading-6 text-slate-600">
                If you already have an eMhare account, select <strong>Continue Application</strong>.
                Otherwise, select <strong>Start a new Application</strong> to register.
              </p>
            </div>
          </li>
          <li class="grid grid-cols-[2rem_1fr] gap-4 py-5">
            <span class="text-lg font-semibold tabular-nums text-uzazure-700" aria-hidden="true"
              >02</span
            >
            <div>
              <h3 class="font-bold">Choose your programmes</h3>
              <p class="mt-1 text-sm leading-6 text-slate-600">
                Choose an available application type and list your programmes in order of
                preference.
              </p>
            </div>
          </li>
          <li class="grid grid-cols-[2rem_1fr] gap-4 py-5">
            <span class="text-lg font-semibold tabular-nums text-uzazure-700" aria-hidden="true"
              >03</span
            >
            <div>
              <h3 class="font-bold">Upload your documents</h3>
              <p class="mt-1 text-sm leading-6 text-slate-600">
                Upload each required document. If you paid by bank, attach your receipt under
                Application fee.
              </p>
            </div>
          </li>
          <li class="grid grid-cols-[2rem_1fr] gap-4 py-5">
            <span class="text-lg font-semibold tabular-nums text-uzazure-700" aria-hidden="true"
              >04</span
            >
            <div>
              <h3 class="font-bold">Submit your application</h3>
              <p class="mt-1 text-sm leading-6 text-slate-600">
                Check that all required sections are complete, then submit for review. Sign in to
                check its status.
              </p>
            </div>
          </li>
        </ol>
      </section>

      <section
        id="before-you-apply"
        class="emhare-panel self-start p-6 sm:p-7"
        aria-labelledby="preparation-heading"
      >
        <h2 id="preparation-heading" class="text-2xl font-semibold tracking-tight text-emhare-navy">
          Before you apply
        </h2>
        <dl class="mt-6 space-y-5 text-sm">
          <div>
            <dt class="font-bold">Email address</dt>
            <dd class="mt-1 leading-6 text-slate-600">Use an email address you can access.</dd>
          </div>
          <div>
            <dt class="font-bold">Identity and academic documents</dt>
            <dd class="mt-1 leading-6 text-slate-600">
              Prepare clear copies of your identity document and academic results. Your application
              lists the documents you need.
            </dd>
          </div>
          <div>
            <dt class="font-bold">File formats and size</dt>
            <dd class="mt-1 leading-6 text-slate-600">
              Use PDF, JPEG or PNG files, up to 10 MB each. Check that names, grades and document
              numbers are legible.
            </dd>
          </div>
        </dl>
      </section>
    </div>

    <section id="questions" class="border-t border-slate-200" aria-labelledby="questions-heading">
      <div
        class="mx-auto grid max-w-7xl gap-6 px-5 py-10 sm:px-8 lg:grid-cols-[minmax(0,1fr)_minmax(0,2fr)] lg:gap-16"
      >
        <div>
          <h2 id="questions-heading" class="text-2xl font-semibold tracking-tight text-emhare-navy">
            Questions about applying
          </h2>
        </div>
        <div class="divide-y divide-slate-200 border-y border-slate-200 text-sm">
          <details class="group py-4">
            <summary
              class="cursor-pointer py-1 font-bold text-uzazure-800 focus-visible:outline-2 focus-visible:outline-offset-4"
            >
              Can I return to an unfinished application?
            </summary>
            <p class="mt-3 leading-6 text-slate-600">
              Yes. Sign in with the same account to open your draft and finish the remaining
              sections. Admissions can review your application only after you submit it.
            </p>
          </details>
          <details class="group py-4">
            <summary
              class="cursor-pointer py-1 font-bold text-uzazure-800 focus-visible:outline-2 focus-visible:outline-offset-4"
            >
              Do I need to pay an application fee?
            </summary>
            <p class="mt-3 leading-6 text-slate-600">
              Your application shows whether a fee applies. If you paid by bank, you can submit
              after uploading your receipt. Admissions needs confirmed payment or an authorised
              waiver before reviewing a fee-paying application.
            </p>
          </details>
          <details class="group py-4">
            <summary
              class="cursor-pointer py-1 font-bold text-uzazure-800 focus-visible:outline-2 focus-visible:outline-offset-4"
            >
              Where will I find my admission decision?
            </summary>
            <p class="mt-3 leading-6 text-slate-600">
              Sign in to check your application status. When Admissions publishes an offer, you can
              read the official letter and accept or decline it in your account.
            </p>
          </details>
        </div>
      </div>
    </section>
  </main>
</template>
