<script setup lang="ts">
// Author: Tinashe K
import EmhareGatewayMasthead from "@emhare/portal-shell/components/public/EmhareGatewayMasthead.vue";
import {
  portalDestinationUrl,
  portalSignInFragment,
  publicGatewayUrl,
} from "@emhare/portal-shell/utils/portal-routing";
definePageMeta({ public: true });
const topics = [
  {
    slug: "student-email",
    title: "Student email",
    intro: "Your student record",
    body: "Sign in to the student portal and open Overview, then Student identity, to check the email address on your record. Registry handles corrections to your official email address.",
    help: "For mailbox activation or access problems, contact the University and ask for ICT support.",
    action: "Open student portal",
    href: portalDestinationUrl("student") + portalSignInFragment,
  },
  {
    slug: "terms",
    title: "Terms and conditions",
    intro: "Using eMhare",
    body: "Use your own account and check your details before submitting an application or registering for modules. Keep your sign-in details private and sign out on shared computers.",
    help: "For formal conditions of admission and registration, refer to your offer letter and the applicable University regulations.",
    action: "University regulations",
    href: "https://www.uz.ac.zw/index.php/current-students/student-affairs/ordinance30",
  },
  {
    slug: "privacy",
    title: "Privacy policy",
    intro: "Personal information in eMhare",
    body: "The portal uses the information you submit to process applications, maintain student records and provide academic services. You can check your contact details in your profile.",
    help: "For the University’s formal privacy policy or to request a correction, contact the University. Keep identity documents and account passwords out of public messages.",
    action: "University contacts",
    href: "https://www.uz.ac.zw/index.php/contact-uz",
  },
];
const route = useRoute();
const topic = computed(() => topics.find((item) => item.slug === route.params.topic));
if (!topic.value)
  throw createError({ statusCode: 404, statusMessage: "Information page not found" });
</script>
<template>
  <div class="min-h-screen bg-emhare-canvas text-emhare-ink">
    <EmhareGatewayMasthead />
    <main v-if="topic" class="mx-auto max-w-4xl px-5 py-10">
      <a class="text-emhare-navy underline" :href="publicGatewayUrl()">Return to eMhare</a>
      <article class="mt-6 space-y-5 rounded-md border-t-4 border-[#cb920e] bg-white p-7 shadow-sm">
        <h1 class="text-3xl font-bold text-emhare-navy">{{ topic.title }}</h1>
        <h2 class="text-xl font-semibold">{{ topic.intro }}</h2>
        <p>{{ topic.body }}</p>
        <p>{{ topic.help }}</p>
        <div class="flex flex-wrap items-center gap-6">
          <a class="rounded-md bg-[#001f6e] px-5 py-3 text-white" :href="topic.href">{{
            topic.action
          }}</a>
          <a
            v-if="topic.slug !== 'privacy'"
            class="text-emhare-navy underline"
            href="https://www.uz.ac.zw/index.php/contact-uz"
            >University contacts</a
          >
        </div>
      </article>
    </main>
  </div>
</template>
