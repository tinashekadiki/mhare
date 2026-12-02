// Author: Tinashe K
import { flushPromises, shallowMount } from "@vue/test-utils";
import { computed, onMounted, reactive, ref } from "vue";
import { afterEach, expect, it, vi } from "vitest";
import ReferencePage from "../../pages/references/[token].vue";

afterEach(() => {
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
});

it("loads and submits an anonymous referee reference through the deployment gateway", async () => {
  const reference = {
    applicantName: "Test applicant",
    applicationNumber: "A001",
    status: "OPENED",
  };
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(reference)
    .mockResolvedValueOnce({ ...reference, status: "SUBMITTED" });
  vi.stubEnv("VITE_EMHARE_API_BASE", "/mhare");
  for (const [name, value] of Object.entries({ computed, onMounted, reactive, ref }))
    vi.stubGlobal(name, value);
  vi.stubGlobal("definePageMeta", vi.fn());
  vi.stubGlobal("useRoute", () => ({ params: { token: "ref/one?x" } }));
  vi.stubGlobal("useEmhareApi", () => ({ errorMessage: vi.fn() }));
  vi.stubGlobal("useEmhareConfirm", () => ({ showError: vi.fn() }));
  vi.stubGlobal("$fetch", fetch);
  const wrapper = shallowMount(ReferencePage, {
    global: {
      stubs: {
        UCard: { template: "<section><slot/></section>" },
        UIcon: true,
        UAlert: true,
        UFormField: true,
        UInput: true,
        USelect: true,
        UTextarea: true,
        UCheckbox: true,
        UButton: true,
      },
    },
  });
  try {
    await flushPromises();
    const endpoint = "/api/admissions/referee-references/ref%2Fone%3Fx";
    expect(fetch).toHaveBeenNthCalledWith(1, endpoint, { baseURL: "/mhare" });
    const view = wrapper.vm as unknown as {
      form: Record<string, unknown>;
      submitReference: () => Promise<void>;
    };
    const answers = {
      relationshipToApplicant: "Supervisor",
      yearsKnown: 2,
      recommendation: "RECOMMEND",
      comments: "The applicant completed the programme.",
      declarationAccepted: true,
    };
    Object.assign(view.form, answers);
    await view.submitReference();
    expect(fetch).toHaveBeenNthCalledWith(2, endpoint, {
      baseURL: "/mhare",
      method: "POST",
      body: answers,
    });
    expect(wrapper.text()).toContain("Reference submitted");
  } finally {
    wrapper.unmount();
  }
});
