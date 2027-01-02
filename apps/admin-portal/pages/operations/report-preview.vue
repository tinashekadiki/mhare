<script setup lang="ts">
// Author: Tinashe K
import EmhareReportPreview from "@emhare/portal-shell/components/reports/EmhareReportPreview.vue";
import { reportEndpoints, type ReportSource } from "@emhare/portal-shell/utils/report-downloads";
definePageMeta({ layout: "dashboard", key: (route) => route.fullPath });
const route = useRoute();
const source = String(route.query.source) as ReportSource;
const job = String(route.query.job);
if (
  !Object.hasOwn(reportEndpoints, source) ||
  !/^[\da-f]{8}(?:-[\da-f]{4}){3}-[\da-f]{12}$/i.test(job)
)
  throw createError({ statusCode: 404, statusMessage: "Invalid report reference" });
</script>
<template><EmhareReportPreview :source="source" :job="job" /></template>
