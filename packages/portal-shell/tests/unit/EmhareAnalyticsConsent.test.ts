// Author: Tinashe K
import { mount, type VueWrapper } from "@vue/test-utils";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import App from "../../app.vue";
import { nextTick, reactive, inject, defineComponent, h } from "vue";
import EmhareAnalyticsConsent from "../../components/shell/EmhareAnalyticsConsent.vue";

const projectId = "testproject";
const preferenceKey = "emhare:analytics:" + projectId;
const tag = () =>
  document.querySelector<HTMLScriptElement>('script[src^="https://www.clarity.ms/tag/"]');
const route = reactive({
  fullPath: "/operations",
  meta: { layout: "default" },
  params: {} as Record<string, string>,
});
const choose = (label: string) =>
  view
    .findAll("button")
    .find((b) => b.text() === label)!
    .trigger("click");
let view: VueWrapper;
const removeGuard = vi.fn();
const beforeResolve = vi.fn().mockReturnValue(removeGuard);
async function openPortal(id = projectId) {
  view = mount(EmhareAnalyticsConsent, { props: { projectId: id } });
  await nextTick();
}
beforeEach(() => {
  vi.stubGlobal("useRoute", () => route);
  vi.stubGlobal("useRouter", () => ({ beforeResolve }));
  const append = document.head.appendChild.bind(document.head);
  vi.spyOn(document.head, "appendChild").mockImplementation((node) => {
    if (node instanceof HTMLScriptElement) node.type = "application/x-test";
    return append(node);
  });
  route.fullPath = "/operations";
  route.params = {};
});
afterEach(() => {
  view.unmount();
  tag()?.remove();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
  route.meta.layout = "default";
  localStorage.clear();
  Reflect.deleteProperty(window, "clarity");
});

it.each(["", "../invalid"])("disables analytics without a valid deployment ID %s", async (id) => {
  await openPortal(id);
  expect(view.text()).toBe("");
  expect(tag()).toBeNull();
});

it("waits for opt-in, remembers refusal, and lets the visitor change their mind", async () => {
  await openPortal();
  expect(view.text()).toContain("Microsoft Clarity");
  expect(tag()).toBeNull();
  await choose("Decline");
  expect(localStorage.getItem(preferenceKey)).toBe("denied");
  view.unmount();
  await openPortal();
  expect(view.text()).not.toContain("Allow analytics");
  expect(tag()).toBeNull();
  await choose("Analytics settings");
  await choose("Allow analytics");
  expect(tag()?.src).toBe("https://www.clarity.ms/tag/" + projectId);
  expect(tag()?.referrerPolicy).toBe("origin");
  expect(Reflect.get(window, "clarity").q).toEqual([
    ["consentv2", { ad_Storage: "denied", analytics_Storage: "granted" }],
  ]);
  const clarity = vi.fn();
  vi.stubGlobal("clarity", clarity);
  await choose("Analytics settings");
  await choose("Decline");
  expect(clarity).toHaveBeenCalledWith("consentv2", {
    ad_Storage: "denied",
    analytics_Storage: "denied",
  });
  expect(clarity).toHaveBeenCalledWith("stop");
  expect(tag()).toBeNull();
});

it.each([
  "/auth/callback",
  "/auth/redirect",
  "/references/private",
  "/search?email=private",
  "/home#token",
  "/applications/123",
])("excludes sensitive navigation to %s", async (path) => {
  localStorage.setItem(preferenceKey, "granted");
  route.fullPath = path;
  if (path.includes("123")) route.params = { applicationId: "123" };
  await openPortal();
  expect(tag()).toBeNull();
  route.params = {};
  route.fullPath = "/";
  await nextTick();
  const initial = tag();
  expect(initial).toBeTruthy();
  route.fullPath = "/operations";
  await nextTick();
  expect(tag()).toBe(initial);
  route.fullPath = "/auth/callback";
  await nextTick();
  expect(tag()).toBeNull();
});
it("honours withdrawal in another portal and ignores unrelated storage changes", async () => {
  localStorage.setItem(preferenceKey, "granted");
  await openPortal();
  window.dispatchEvent(new StorageEvent("storage", { key: "other" }));
  expect(tag()).toBeTruthy();
  localStorage.removeItem(preferenceKey);
  window.dispatchEvent(new StorageEvent("storage", { key: preferenceKey }));
  await nextTick();
  expect(tag()).toBeNull();
  expect(view.text()).toContain("Allow analytics");
});
it("keeps the app usable when storage is blocked", async () => {
  vi.spyOn(Storage.prototype, "getItem").mockImplementation(() => {
    throw Error("blocked");
  });
  vi.spyOn(Storage.prototype, "setItem").mockImplementation(() => {
    throw Error("blocked");
  });
  await openPortal();
  expect(tag()).toBeNull();
  await choose("Decline");
  expect(view.text()).toContain("Analytics settings");
});

it("stops recording before navigation exposes identifiers to the browser", async () => {
  localStorage.setItem(preferenceKey, "granted");
  await openPortal();
  const guard = beforeResolve.mock.lastCall![0];
  guard({ fullPath: "/operations", params: {} });
  expect(tag()).toBeTruthy();
  guard({ fullPath: "/references/confidential", params: { token: "confidential" } });
  expect(tag()).toBeNull();
  route.fullPath = "/references/confidential";
  await nextTick();
  route.fullPath = "/operations";
  await nextTick();
  expect(tag()).toBeTruthy();
  window.dispatchEvent(new StorageEvent("storage", { key: null }));
  expect(tag()).toBeTruthy();
});

it("lets dashboard users reopen their settings through the account menu", async () => {
  vi.stubEnv("VITE_EMHARE_CLARITY_PROJECT_ID", projectId);
  route.meta.layout = "dashboard";
  localStorage.setItem(preferenceKey, "denied");
  const page = defineComponent({
    setup() {
      const open = inject<() => void>("openAnalyticsSettings");
      return () => h("button", { onClick: open }, "Account menu");
    },
  });
  view = mount(App, {
    global: {
      mocks: { $router: { hasRoute: () => false } },
      stubs: {
        UApp: { template: "<div><slot /></div>" },
        NuxtLayout: { template: "<div><slot /></div>" },
        NuxtPage: page,
        NuxtLink: true,
      },
    },
  });
  await nextTick();
  expect(view.text()).not.toContain("Allow analytics");
  await choose("Account menu");
  expect(view.text()).toContain("Allow analytics");
  await choose("Decline");
  expect(tag()).toBeNull();
});

it.each([
  { ownFooter: true, name: "index", links: 0 },
  { ownFooter: false, name: "index", links: 2 },
  { ownFooter: false, name: "help", links: 1 },
])("renders $links help links on $name with ownFooter=$ownFooter", ({ ownFooter, name, links }) => {
  view = mount(App, {
    global: {
      mocks: {
        $router: { hasRoute: () => true, resolve: () => ({ meta: { helpAudience: "student" } }) },
        $route: { name, path: "/", meta: { ownFooter } },
      },
      stubs: {
        UApp: { template: "<div><slot/></div>" },
        NuxtLayout: true,
        NuxtPage: true,
        NuxtLink: { props: ["to"], template: '<a :href="to"><slot/></a>' },
      },
    },
  });
  expect(view.find("footer").exists()).toBe(!ownFooter);
  expect(view.findAll("footer a")).toHaveLength(links);
});
