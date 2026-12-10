// Author: Tinashe K
import { flushPromises, shallowMount } from "@vue/test-utils";
import { computed, onMounted, reactive, ref } from "vue";
import { afterEach, expect, it, vi } from "vitest";
import ReferencePage from "../../pages/references/[token].vue";

afterEach(() => {
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
});

it.each(["optional", "required", "existing", "retry"] as const)(
  "submits an anonymous reference with a %s letter through the deployment gateway",
  async (scenario) => {
    const reference = {
      applicantName: "Test applicant",
      applicationNumber: "A001",
      status: "OPENED",
      letterRequired: scenario !== "optional",
      letterFileName: scenario === "existing" ? "saved.pdf" : null,
    };
    const fetch = vi.fn().mockResolvedValueOnce(reference);
    if (scenario === "required" || scenario === "retry") {
      fetch.mockResolvedValueOnce({ ...reference, letterFileName: "new.pdf" });
      if (scenario === "retry")
        fetch.mockRejectedValueOnce(new Error("Response temporarily unavailable"));
    }
    fetch.mockResolvedValueOnce({ ...reference, status: "SUBMITTED" });
    const showError = vi.fn();
    vi.stubEnv("NUXT_PUBLIC_API_BASE", undefined);
    vi.stubEnv("VITE_EMHARE_API_BASE", "/mhare");
    for (const [name, value] of Object.entries({ computed, onMounted, reactive, ref }))
      vi.stubGlobal(name, value);
    vi.stubGlobal("definePageMeta", vi.fn());
    vi.stubGlobal("useRoute", () => ({ params: { token: "ref/one?x" } }));
    vi.stubGlobal("useEmhareApi", () => ({ errorMessage: vi.fn() }));
    vi.stubGlobal("useEmhareConfirm", () => ({ showError }));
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
        selectLetter: (event: Event) => void;
      };
      const answers = {
        relationshipToApplicant: "Supervisor",
        yearsKnown: 2,
        recommendation: "RECOMMEND",
        comments: "The applicant completed the programme.",
        declarationAccepted: true,
      };
      Object.assign(view.form, answers);
      if (scenario === "required" || scenario === "retry") {
        view.selectLetter({ target: { files: null } } as unknown as Event);
        await view.submitReference();
        expect(fetch).toHaveBeenCalledTimes(1);
        const attachment = new File(["reference letter"], "new.pdf", { type: "application/pdf" });
        view.selectLetter({ target: { files: { item: () => attachment } } } as unknown as Event);
        await view.submitReference();
        const [letterEndpoint, options] = fetch.mock.calls[1]!;
        expect(letterEndpoint).toBe(endpoint + "/letter");
        expect(options.method).toBe("POST");
        expect(options.body.get("file").name).toBe("new.pdf");
        if (scenario === "retry") {
          expect(showError).toHaveBeenCalledOnce();
          await view.submitReference();
          expect(fetch.mock.calls.filter(([url]) => url === letterEndpoint)).toHaveLength(1);
        }
      } else {
        await view.submitReference();
      }
      expect(fetch).toHaveBeenLastCalledWith(endpoint, {
        baseURL: "/mhare",
        method: "POST",
        body: answers,
      });
      expect(wrapper.text()).toContain("Reference submitted");
    } finally {
      wrapper.unmount();
    }
  },
);
