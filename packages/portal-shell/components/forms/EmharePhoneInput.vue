<script lang="ts">
// Author: Tinashe K
import { getCountries, getCountryCallingCode, type CountryCode } from "libphonenumber-js/max";

const names = new Intl.DisplayNames(["en"], { type: "region" });
const countries = getCountries()
  .map((code) => ({
    code,
    name: names.of(code)!,
    dial: getCountryCallingCode(code),
  }))
  .sort((left, right) => left.name.localeCompare(right.name, "en"));
</script>

<script setup lang="ts">
import { computed, ref, watch, watchEffect } from "vue";
import { phoneNumber, zimbabweMobile } from "../../utils/phone-number";

const props = defineProps<{
  modelValue?: string | null;
  label: string;
  id?: string;
  name?: string;
  description?: string;
  hint?: string;
  error?: string;
  disabled?: boolean;
  readonly?: boolean;
  required?: boolean;
  zimbabweMobileOnly?: boolean;
}>();
const emit = defineEmits<{ "update:modelValue": [value: string] }>();
const country = ref<CountryCode>("ZW");
const prefix = computed(() => "+" + getCountryCallingCode(country.value));
const draft = ref("");
const control = ref<{ inputRef?: HTMLInputElement }>();
const editing = ref(false);
const validationError = computed(() => {
  if (!draft.value.trim()) return "";
  if (props.zimbabweMobileOnly && !zimbabweMobile(draft.value))
    return "Enter a Zimbabwean mobile number.";
  return phoneNumber(draft.value, country.value) ? "" : "Enter a valid phone number.";
});

watchEffect(() => control.value?.inputRef?.setCustomValidity(validationError.value));

function format(value: string) {
  const number = phoneNumber(value, country.value);
  if (number?.country && (!props.zimbabweMobileOnly || number.country === "ZW")) {
    country.value = number.country;
    draft.value = number.formatInternational().slice(prefix.value.length).trim();
  } else {
    draft.value = number?.formatInternational() ?? value;
  }
}

// Keep the caret in place when the parent echoes the canonical value back.
let lastInput: string | undefined;
watch(
  () => props.modelValue,
  (value) => {
    if (value !== lastInput || value === undefined) {
      country.value = "ZW";
      format(value ?? "");
      editing.value = false;
    }
    lastInput = undefined;
  },
  { immediate: true },
);

function update(value: string) {
  editing.value = true;
  draft.value = value;
  const input = value.trim();
  const parsed = phoneNumber(input, country.value);
  const international = /^(\+|00)/.test(input);
  // Preserve invalid edits so a previously valid number cannot be submitted in their place.
  lastInput =
    parsed?.number ??
    (input && !international && country.value !== "ZW" ? prefix.value + input : input);
  emit("update:modelValue", lastInput);
}

function finish() {
  editing.value = false;
  format(draft.value.trim());
}

function changeCountry(event: Event) {
  country.value = (event.target as HTMLSelectElement).value as CountryCode;
  update(draft.value);
  finish();
}
</script>

<template>
  <UFormField
    class="w-full min-w-0"
    :name="name"
    :label="label"
    :description="description"
    :hint="hint"
    :required="required"
    :error="(!editing && validationError) || error"
  >
    <div class="flex items-center gap-1.5" dir="ltr">
      <div
        v-if="!draft.trim().startsWith('+') && !draft.trim().startsWith('00')"
        class="relative flex h-8 shrink-0 items-center gap-1 rounded-md bg-default px-2 text-sm tabular-nums ring ring-inset ring-accented focus-within:ring-2 focus-within:ring-primary"
      >
        <span aria-hidden="true"
          >{{ country }} {{ prefix }}<span v-if="!zimbabweMobileOnly"> ▾</span></span
        >
        <select
          aria-label="Dialling code"
          :value="country"
          :disabled="disabled || readonly || zimbabweMobileOnly"
          class="absolute inset-0 w-full cursor-pointer opacity-0 disabled:cursor-default"
          @change="changeCountry"
        >
          <option v-for="item in countries" :key="item.code" :value="item.code">
            {{ item.name }} (+{{ item.dial }})
          </option>
        </select>
      </div>
      <UInput
        ref="control"
        :id="id"
        :model-value="draft"
        type="tel"
        autocomplete="tel"
        inputmode="tel"
        :aria-label="label"
        :disabled="disabled"
        :readonly="readonly"
        :required="required"
        class="min-w-0 flex-1"
        @update:model-value="update"
        @blur="finish"
        @invalid="finish"
      />
    </div>
  </UFormField>
</template>
