// Author: Tinashe K
import { beforeEach, vi } from "vitest";
import { academicPageFixture } from "../../support/academic-page-fixture";
import { defineComponent, h, resolveComponent } from "vue";

import { requestRegisterPage } from "../../../packages/portal-shell/utils/register-page";
export function academicQueries(resource: string) {
  return vi
    .mocked(requestRegisterPage)
    .mock.calls.filter(([, name]) => name === resource)
    .map(([, , params]) => params);
}
export function readCount(resource: string) {
  return academicQueries(resource).length;
}
beforeEach(() => {
  vi.mocked(requestRegisterPage).mockClear();
});
export async function waitForSearch() {
  await new Promise((resolve) => setTimeout(resolve, 280));
}
function fixture() {
  return (globalThis as any).useAcademicSetup();
}
vi.mock("../../../packages/portal-shell/utils/register-page", async (importOriginal) => ({
  ...(await importOriginal<object>()),
  requestRegisterPage: vi.fn(async (_api: any, resource: string, params: Record<string, any>) => {
    const source = fixture();
    if (source.loadError?.value) throw new Error(source.loadError.value);
    if (!source.overview.value) throw new Error(source.loadError?.value || "Catalogue unavailable");
    if (source.failingRegister === resource) throw new Error("Unavailable");
    const overview = params.deleted ? source.deleted : source.overview.value;
    return academicPageFixture(overview, resource, params);
  }),
}));
vi.mock("../../../packages/portal-shell/components/forms/EmhareRemoteSelect.vue", () => ({
  default: defineComponent({
    name: "AcademicSelectStub",
    inheritAttrs: false,
    props: ["resource", "params", "items", "modelValue", "multiple"],
    emits: ["selected", "update:modelValue"],
    setup(props, { attrs, emit }) {
      const select = resolveComponent("USelectMenu");
      return () => {
        const overview = fixture().overview.value;
        const rows = academicPageFixture(overview, props.resource, props.params ?? {}).items;
        const selectedIds = [props.modelValue].flat();
        const selected = (overview?.[props.resource] ?? []).filter(
          (item: any) =>
            selectedIds.includes(item.id) && !rows.some((row: any) => row.id === item.id),
        );
        return h(select, {
          ...attrs,
          modelValue: props.modelValue,
          multiple: props.multiple,
          "value-key": "value",
          items: [
            ...(props.items ?? []),
            ...[...rows, ...selected].map((item: any) => ({
              label: [item.code, item.name].filter(Boolean).join(" · "),
              value: item.id,
            })),
          ],
          "onUpdate:modelValue": (value: any) => {
            emit("update:modelValue", value);
            emit(
              "selected",
              rows.find((item: any) => item.id === value),
            );
          },
        });
      };
    },
  }),
}));
