// Author: Tinashe K
import { flushPromises, mount } from "@vue/test-utils";
import { expect, it, vi } from "vitest";
import AccessPage from "../../pages/auth/access.vue";

vi.stubGlobal("definePageMeta", vi.fn());
it("checks pending approvals, retries transient errors, and opens only the effective portal", async () => {
  vi.useFakeTimers({ toFake: ["setInterval", "clearInterval"] });
  const auth = {
    loadUser: vi.fn().mockResolvedValue({}),
    syncCoreUser: vi.fn().mockResolvedValue({ portalAccess: "NONE", portalApprovalPending: true }),
    login: vi.fn(),
    logout: vi.fn(),
    redirectToAssignedPortal: vi.fn(),
  };
  vi.stubGlobal("useEmhareAuth", () => auth);
  const page = mount(AccessPage, {
    global: {
      stubs: {
        EmhareAuthPanel: {
          props: ["title", "description"],
          template: "<main>{{title}} {{description}}<slot/></main>",
        },
        UButton: { template: "<button><slot/></button>" },
      },
    },
  });
  try {
    await flushPromises();
    expect(page.text()).toContain("Role approval pending");
    expect(auth.redirectToAssignedPortal).not.toHaveBeenCalled();
    auth.syncCoreUser.mockRejectedValueOnce(new Error("temporary"));
    await vi.advanceTimersByTimeAsync(15000);
    expect(page.text()).toContain("Could not check access");
    auth.syncCoreUser.mockResolvedValueOnce({ portalAccess: "ADMIN" });
    await vi.advanceTimersByTimeAsync(15000);
    expect(auth.redirectToAssignedPortal).toHaveBeenCalledTimes(1);
    auth.syncCoreUser.mockResolvedValueOnce({ portalAccess: "NONE" });
    await page.findAll("button")[0]!.trigger("click");
    await flushPromises();
    expect(page.text()).toContain("No portal access");
    await vi.advanceTimersByTimeAsync(15000);
    expect(auth.syncCoreUser).toHaveBeenCalledTimes(4);
    await page.findAll("button")[1]!.trigger("click");
    expect(auth.logout).toHaveBeenCalledOnce();
    auth.loadUser.mockResolvedValue(null);
    await page.findAll("button")[0]!.trigger("click");
    await flushPromises();
    expect(page.text()).toContain("Session ended");
    await page.get("button").trigger("click");
    expect(auth.login).toHaveBeenCalledOnce();
  } finally {
    page.unmount();
    vi.useRealTimers();
  }
});

it("avoids duplicate requests and ignores approval after the screen closes", async () => {
  let finish!: (profile: object) => void;
  const auth = {
    loadUser: vi.fn().mockResolvedValue({}),
    syncCoreUser: vi.fn(
      () =>
        new Promise((resolve) => {
          finish = resolve;
        }),
    ),
    redirectToAssignedPortal: vi.fn(),
  };
  vi.stubGlobal("useEmhareAuth", () => auth);
  const page = mount(AccessPage, {
    global: {
      stubs: {
        EmhareAuthPanel: { template: "<section><slot/></section>" },
        UButton: { template: "<button><slot/></button>" },
      },
    },
  });
  await flushPromises();
  await page.findAll("button")[0]!.trigger("click");
  expect(auth.syncCoreUser).toHaveBeenCalledOnce();
  page.unmount();
  finish({ portalAccess: "ADMIN" });
  await flushPromises();
  expect(auth.redirectToAssignedPortal).not.toHaveBeenCalled();
});
