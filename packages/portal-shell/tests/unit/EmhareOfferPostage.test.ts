// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { defineComponent, ref, computed } from "vue";
import { describe, it, expect, vi, beforeEach } from "vitest";
import EmhareOfferPostage from "../../components/domain/admissions/EmhareOfferPostage.vue";

const request = vi.fn();
const confirmAction = vi.fn();
const showError = vi.fn();
Object.assign(globalThis, { ref, computed });
vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: String }));
vi.stubGlobal("useEmhareConfirm", () => ({ confirmAction, showError }));
const publication = {
  id: "pub2",
  documentVersionId: "doc2",
  sequence: 2,
  current: true,
  portalPublishedAt: "2026-03-01T08:00:00Z",
  publishedByUserId: "maker",
  emailStatus: "SENT",
  emailStatusAt: "2026-03-01T08:00:00Z",
  emailFailureReason: null,
  supersededAt: null,
};
function render(canRecord = true, history = false) {
  return mount(EmhareOfferPostage, {
    props: {
      offerId: "offer1",
      address: "Box 10",
      publication: {
        ...publication,
        postalDispatches: history
          ? [
              {
                id: "post",
                recipientAddress: "Box 10",
                trackingReference: "ZW123",
                postedAt: publication.portalPublishedAt,
                recordedByUserId: "clerk",
              },
            ]
          : [],
      },
      canRecord,
    },
    global: {
      stubs: {
        UButton: defineComponent({
          props: ["label", "disabled"],
          template: '<button :disabled="disabled">{{label}}</button>',
        }),
        EmhareFormField: defineComponent({
          props: ["modelValue", "label"],
          emits: ["update:modelValue"],
          template:
            '<input :aria-label="label" :value="modelValue" @input="$emit(\'update:modelValue\', $event.target.value)">',
        }),
      },
    },
  });
}
describe("postal dispatch", () => {
  beforeEach(() => vi.clearAllMocks());
  it("shows recorded postage after the operator's recording duty ends", () => {
    expect(render(false, false).text()).toBe("");
    const wrapper = render(false, true);
    expect(wrapper.text()).toContain("ZW123");
    expect(wrapper.find("button").exists()).toBe(false);
  });
  it("records the selected version and retries the same entry after a lost response", async () => {
    const wrapper = render();
    await wrapper.get("button").trigger("click");
    await wrapper.get('[aria-label="Tracking reference (optional)"]').setValue("ZW120");
    await wrapper.get('input[type="datetime-local"]').setValue("2026-03-05T13:20");
    const save = () =>
      wrapper
        .findAll("button")
        .find((button) => button.text() === "Save postage")!
        .trigger("click");
    request.mockRejectedValueOnce(new Error("Timeout")).mockResolvedValueOnce({});
    await save();
    await flushPromises();
    expect(showError).toHaveBeenCalled();
    await save();
    await flushPromises();
    expect(request.mock.calls[0]).toEqual(request.mock.calls[1]);
    expect(request.mock.calls[0]).toEqual([
      "/api/admissions/offers/offer1/publications/pub2/postal-dispatches",
      {
        method: "POST",
        body: {
          requestId: expect.any(String),
          recipientAddress: "Box 10",
          trackingReference: "ZW120",
          postedAt: new Date("2026-03-05T13:20").toISOString(),
        },
      },
    ]);
    expect(wrapper.emitted("saved")).toHaveLength(1);
    await wrapper.get("button").trigger("click");
    await wrapper
      .findAll("button")
      .find((button) => button.text() === "Cancel")!
      .trigger("click");
    expect(wrapper.find("input").exists()).toBe(false);
  });
});
