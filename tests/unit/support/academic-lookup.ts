// Author: Tinashe K
import { beforeEach, vi } from "vitest";
import { defineComponent, h, onMounted, ref, resolveComponent } from "vue";
import { useAcademicSetup } from "../../../packages/portal-shell/composables/useAcademicSetup";
import { academicPageFixture } from "../../support/academic-page-fixture";
export function lookupPage(path: string, fixture: any) {
  const url = new URL(path, "https://example.test");
  return academicPageFixture(
    fixture,
    url.pathname.split("/").pop()!,
    Object.fromEntries(url.searchParams),
  );
}
beforeEach(() => {
  vi.stubGlobal("useAcademicSetup", useAcademicSetup);
});
vi.mock("../../../packages/portal-shell/components/forms/EmhareRemoteSelect.vue", () => ({
  default: defineComponent({
    name: "EmhareRemoteSelect",
    inheritAttrs: false,
    props: ["resource", "params", "modelValue", "items", "multiple"],
    emits: ["selected", "update:modelValue"],
    setup(props, { attrs, emit }) {
      const select = resolveComponent("USelectMenu");
      const options = ref<any[]>([]);
      const api = (globalThis as any).useEmhareApi();
      onMounted(async () => {
        const query = new URLSearchParams(props.params);
        try {
          options.value =
            (
              await api.request(
                props.resource.startsWith("/api/")
                  ? props.resource + "?" + query
                  : (props.resource === "templates"
                      ? "/api/notifications"
                      : props.resource === "approvedExamSessions"
                        ? "/api/timetabling"
                        : props.resource === "applicationTypes"
                          ? "/api/admissions"
                          : "users roles permissions roleGrants userAssignments workflowTasks myWorkflowTasks governedRoles authorisationCapabilities authorisationApprovals keycloakSync lookupSets lookupValues countries"
                                .split(" ")
                                .includes(props.resource)
                            ? "/api/core"
                            : props.resource === "studentEnrolments"
                              ? "/api/student-records/conversions"
                              : [
                                    "transferEnrolments",
                                    "confirmedRegistrations",
                                    "serviceRegistrations",
                                  ].includes(props.resource)
                                ? "/api/student-records"
                                : "/api/academic") +
                      "/lookups/" +
                      props.resource +
                      "?" +
                      query,
              )
            ).items ?? [];
        } catch {
          options.value = [];
        }
      });
      return () =>
        h(select, {
          ...attrs,
          modelValue: props.modelValue,
          items: [
            ...(props.items ?? []),
            ...options.value.map((row) => ({
              label: [row.code, row.name].filter(Boolean).join(" · "),
              value: row.id,
            })),
          ],
          "onUpdate:modelValue": (value: any) => {
            emit("update:modelValue", value);
            emit(
              "selected",
              options.value.find((row) => row.id === value),
            );
          },
        });
    },
  }),
}));
