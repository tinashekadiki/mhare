// Author: Tinashe K
import { defineComponent, h, onMounted, ref, resolveComponent } from "vue";
import { vi } from "vitest";
export { financeRegisterPage } from "../../support/finance-page-fixture";
vi.mock("../../../packages/portal-shell/components/domain/finance/EmhareFinanceSelect.vue", () => ({
  default: defineComponent({
    inheritAttrs: false,
    props: ["resource", "params", "modelValue"],
    emits: ["selected", "update:modelValue"],
    setup(props, { attrs, emit }) {
      const control = resolveComponent("USelectMenu");
      const items = ref<any[]>([]);
      const api = (globalThis as any).useEmhareApi();
      onMounted(async () => {
        try {
          items.value = (
            await api.request(
              (props.resource === "applicationOptions"
                ? "/api/admissions/application-fee-structures"
                : "/api/finance/registers/" + props.resource) +
                "?" +
                new URLSearchParams(props.params),
            )
          ).items;
        } catch {
          items.value = [];
        }
      });
      return () =>
        h(control, {
          ...attrs,
          modelValue: props.modelValue,
          items: items.value.map((item) => ({
            value: item.id,
            label: [
              item.invoiceNumber ?? item.code ?? item.sourceCurrencyCode,
              item.studentNumber ?? item.name ?? item.rateToBase,
            ].join(" · "),
          })),
          "onUpdate:modelValue": (id: string) => {
            emit("update:modelValue", id);
            emit(
              "selected",
              items.value.find((row) => row.id === id),
            );
          },
        });
    },
  }),
}));
