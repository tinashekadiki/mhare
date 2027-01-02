<script setup lang="ts">
// Author: Tinashe K
import { entryOptions } from "@emhare/portal-shell/utils/qualification-stage";
import { applicationPaths } from "@emhare/portal-shell/utils/portal-access";
const props = defineProps<{ student?: boolean }>();
const paths = applicationPaths(Boolean(props.student));

const {
  auth,
  startOptions,
  loadingOptions,
  creatingApplication,
  attemptedCreate,
  pageError,
  activeStartStep,
  form,
  applicantCategoryItems,
  applyApplicationType,
  selectedApplicationType,
  activeStartStepTitle,
  applicationJourneySteps,
  completedStartStepCount,
  applicationProgressPercentage,
  startStepValidationMessage,
  selectApplicationType,
  selectApplicationStep,
  continueStartJourney,
  loadStartOptions,
} = useApplicationStartJourney(paths.applications);

function intakeLabel(intake: { name: string; endsOn: string; maximumProgrammeChoices: number }) {
  return `${intake.name} · Closes ${intake.endsOn} · up to ${intake.maximumProgrammeChoices} choices`;
}
const navigationSteps = computed(() =>
  applicationJourneySteps.value.map((step) => ({ ...step, description: undefined })),
);
</script>

<template>
  <div data-emhare-workspace class="min-h-screen bg-emhare-canvas text-emhare-ink">
    <EmhareTopNav
      :home-to="paths.home"
      :breadcrumbs="[{ label: 'Applications', to: paths.home }, { label: 'New application' }]"
    >
      <template #actions>
        <UButton
          label="Return to applications"
          icon="i-lucide-arrow-left"
          color="neutral"
          variant="ghost"
          :to="paths.home"
        />
      </template>
    </EmhareTopNav>

    <main class="mx-auto max-w-[80rem] px-4 py-8 sm:px-6 sm:py-10">
      <section v-if="!auth.authenticated.value" class="mx-auto max-w-xl py-16 text-center">
        <h1 class="text-2xl font-semibold text-uzazure-950">Sign in to start an application</h1>
        <UButton
          class="mt-6"
          label="Sign in"
          icon="i-lucide-log-in"
          color="primary"
          size="lg"
          @click="auth.login($router.resolve(paths.applications + '/new').href)"
        />
      </section>

      <div
        v-else
        class="grid min-w-0 grid-cols-[minmax(0,1fr)] gap-6 lg:grid-cols-[16rem_minmax(0,1fr)] lg:items-start lg:gap-8"
      >
        <aside class="min-w-0 lg:sticky lg:top-20 lg:self-start">
          <div class="mb-4 emhare-panel p-4">
            <div class="flex items-center justify-between text-sm">
              <span class="font-semibold text-slate-700">Progress</span>
              <span class="font-semibold text-uzazure-700"
                >{{ applicationProgressPercentage }}%</span
              >
            </div>
            <UProgress
              class="mt-2"
              :model-value="applicationProgressPercentage"
              color="primary"
              size="sm"
            />
            <p class="mt-2 text-xs text-slate-500">
              {{ completedStartStepCount }} of {{ applicationJourneySteps.length }} steps complete
            </p>
          </div>
          <EmhareVerticalStepper
            :steps="navigationSteps"
            :current-step="activeStartStep"
            label="Application process"
            @update:current-step="selectApplicationStep"
          />
        </aside>

        <div class="min-w-0 space-y-4">
          <UAlert
            v-if="pageError"
            color="error"
            variant="soft"
            icon="i-lucide-circle-alert"
            title="Application options unavailable"
            :description="pageError"
          />
          <section id="application-step-editor" class="emhare-panel min-w-0 overflow-hidden">
            <div class="border-b border-slate-200 px-6 py-5 sm:px-8">
              <h1 class="text-xl font-semibold text-slate-900">{{ activeStartStepTitle }}</h1>
            </div>
            <form
              id="application-start-journey"
              class="space-y-5 p-6 sm:p-8"
              @submit.prevent="continueStartJourney"
            >
              <UAlert
                v-if="attemptedCreate && startStepValidationMessage"
                color="warning"
                variant="soft"
                icon="i-lucide-circle-alert"
                title="Complete required fields"
                :description="startStepValidationMessage"
              />
              <EmhareFormField
                v-model="form.applicantCategoryCode"
                name="applicantCategoryCode"
                type="select"
                label="Applicant category"
                :items="applicantCategoryItems"
                required
                :disabled="loadingOptions"
              />
              <EmhareFormField
                :model-value="form.applicationTypeId"
                name="applicationTypeId"
                type="select"
                label="Application type"
                resource="/api/admissions/lookups/startTypes"
                @selected="applyApplicationType"
                required
                :disabled="loadingOptions || !startOptions?.open"
                @update:model-value="selectApplicationType($event as string)"
              />
              <EmhareFormField
                v-model="form.intakeId"
                name="intakeId"
                type="select"
                label="Intake"
                resource="/api/admissions/lookups/startIntakes"
                :params="{ applicationTypeId: form.applicationTypeId }"
                :format-label="intakeLabel"
                required
                :disabled="loadingOptions || !form.applicationTypeId"
              />
              <fieldset v-if="selectedApplicationType?.entryTypeRequired" class="space-y-2">
                <legend class="text-sm font-medium text-highlighted">
                  Entry type <span class="text-error">*</span>
                </legend>
                <label
                  v-for="option in entryOptions"
                  :key="option.value"
                  class="flex cursor-pointer items-center gap-3 rounded-lg border px-4 py-3 text-sm"
                  :class="
                    form.entryType === option.value
                      ? 'border-primary bg-primary/5'
                      : 'border-muted hover:bg-elevated/40'
                  "
                >
                  <input
                    v-model="form.entryType"
                    type="radio"
                    required
                    name="entryType"
                    :value="option.value"
                    class="size-4 accent-uzazure-800"
                  />
                  <span
                    class="flex flex-1 flex-wrap items-baseline justify-between gap-x-4 gap-y-1"
                  >
                    <span class="font-semibold text-highlighted">{{ option.label }}</span>
                    <span class="text-muted">{{ option.path }}</span>
                  </span>
                </label>
              </fieldset>
              <UAlert
                v-if="startOptions && !startOptions.open"
                color="warning"
                variant="soft"
                icon="i-lucide-calendar-x-2"
                title="No applications are currently open"
              >
                <template #actions>
                  <UButton
                    label="Check again"
                    icon="i-lucide-refresh-cw"
                    color="warning"
                    variant="outline"
                    size="sm"
                    :loading="loadingOptions"
                    @click="loadStartOptions"
                  />
                </template>
              </UAlert>
              <p v-if="selectedApplicationType" class="text-sm text-slate-600">
                {{
                  selectedApplicationType.fee.required
                    ? "Application fee required"
                    : "No application fee"
                }}
              </p>
            </form>
            <footer class="flex justify-end border-t border-slate-200 px-6 py-4 sm:px-8">
              <UButton
                label="Next"
                trailing-icon="i-lucide-arrow-right"
                color="primary"
                variant="solid"
                size="lg"
                :loading="creatingApplication"
                @click="continueStartJourney"
              />
            </footer>
          </section>
        </div>
      </div>
    </main>
  </div>
</template>
