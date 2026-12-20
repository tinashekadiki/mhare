// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { afterEach, beforeEach, it, expect, vi } from "vitest";
import Inbox from "../../components/shell/EmhareNotificationInbox.vue";
const request = vi.fn();
const item = {
  id: "a",
  version: 2,
  title: "Notice",
  body: "Message",
  deliveredAt: "2026-09-01T12:00:00Z",
  readAt: null,
};
let wrapper: ReturnType<typeof mount>;
const base = "/api/notifications/my-inbox";
beforeEach(() => {
  request
    .mockReset()
    .mockImplementation(async (path: string) =>
      path.endsWith("unread-count") ? 42 : { items: [item], totalElements: 70 },
    );
  vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: () => "Failed" }));
  mountInbox();
});
function mountInbox() {
  wrapper = mount(Inbox, {
    global: {
      stubs: {
        UPopover: {
          emits: ["update:open"],
          template:
            '<div><button class="open" @click="$emit(\'update:open\',true)">Open</button><slot/><slot name="content"/></div>',
        },
        UButton: { props: ["label"], template: "<button>{{label}}</button>" },
        EmhareCollectionControls: {
          props: ["query"],
          emits: ["change"],
          template:
            "<button class=\"search\" @click=\"$emit('change',{...query,page:1,search:'News',status:'UNREAD'})\">Search</button>",
        },
      },
    },
  });
}
afterEach(() => {
  wrapper.unmount();
  vi.unstubAllGlobals();
});
it("only counts until opened, sends filter and pagination and marks a single item read", async () => {
  await flushPromises();
  expect(request).toHaveBeenCalledTimes(1);
  expect(request).toHaveBeenCalledWith(base + "/unread-count");
  expect(wrapper.text()).toContain("42");
  await wrapper.get(".open").trigger("click");
  await flushPromises();
  expect(wrapper.text()).toContain("Notice");
  expect(request).toHaveBeenCalledWith(expect.stringContaining("?page=0&size=25"));
  request.mockResolvedValueOnce({ ...item, readAt: "2026-12-16T12:00:00Z" });
  await wrapper.get("[data-message]").trigger("click");
  await flushPromises();
  expect(request).toHaveBeenCalledWith(base + "/a/read", {
    method: "PATCH",
    body: { expectedVersion: 2 },
  });
  await wrapper.get(".search").trigger("click");
  await flushPromises();
  expect(request).toHaveBeenCalledWith(
    expect.stringMatching(/page=1.*search=News.*filter.state=UNREAD/),
  );
});
it("reports unavailable pages and empty inboxes", async () => {
  await flushPromises();
  request.mockRejectedValueOnce(new Error("offline"));
  await wrapper.get(".open").trigger("click");
  await flushPromises();
  expect(wrapper.text()).toContain("Failed");
  request.mockResolvedValueOnce({ items: [], totalElements: 0 });
  await wrapper.get(".search").trigger("click");
  await flushPromises();
  expect(wrapper.text()).toContain("No notifications");
});

it("leaves read items unchanged and refreshes the unread filter after acknowledgement", async () => {
  await flushPromises();
  request.mockResolvedValueOnce({
    items: [{ ...item, title: null, readAt: "2026-12-17T12:00:00Z" }],
    totalElements: 1,
  });
  await wrapper.get(".open").trigger("click");
  await flushPromises();
  expect(wrapper.text()).toContain("Notification");
  await wrapper.get("[data-message]").trigger("click");
  expect(request).toHaveBeenCalledTimes(2);
  await wrapper.get(".search").trigger("click");
  await flushPromises();
  request.mockResolvedValueOnce({ ...item, readAt: "2026-12-17T12:00:00Z" });
  await wrapper.get("[data-message]").trigger("click");
  await flushPromises();
  expect(request).toHaveBeenLastCalledWith(expect.stringMatching(/page=0.*filter.state=UNREAD/));
  request.mockRejectedValueOnce(new Error("conflict"));
  await wrapper.get("[data-message]").trigger("click");
  await flushPromises();
  expect(wrapper.text()).toContain("Failed");
});

it.each([true, false])("ignores delayed replies after a new search, failed=%s", async (failed) => {
  await flushPromises();
  const delayed = Promise.withResolvers<unknown>();
  request.mockReturnValueOnce(delayed.promise);
  await wrapper.get(".open").trigger("click");
  await wrapper.get(".search").trigger("click");
  if (failed) delayed.reject(new Error("stale"));
  else delayed.resolve({ items: [], totalElements: 0 });
  await flushPromises();
  expect(wrapper.text()).toContain("Notice");
});

it.each([true, false])(
  "keeps the list available when the badge response is late or unavailable, failure=%s",
  async (failed) => {
    wrapper.unmount();
    const stale = Promise.withResolvers<number>();
    request.mockReturnValueOnce(stale.promise);
    mountInbox();
    await wrapper.get(".open").trigger("click");
    if (failed) stale.reject(new Error("count offline"));
    else stale.resolve(700);
    await flushPromises();
    expect(wrapper.text()).not.toContain("700");
    expect(wrapper.text()).toContain("Notice");
  },
);
it("retries a page and updates only the selected message", async () => {
  await flushPromises();
  request.mockRejectedValueOnce(new Error("offline"));
  await wrapper.get(".open").trigger("click");
  await flushPromises();
  request.mockResolvedValueOnce({
    items: [item, { ...item, id: "b", title: "Receipt" }],
    totalElements: 2,
  });
  await wrapper
    .findAll("button")
    .find((button) => button.text() === "Retry")!
    .trigger("click");
  await flushPromises();
  request.mockResolvedValueOnce({ ...item, title: "Read notice", readAt: "2026-12-17T12:00:00Z" });
  await wrapper.get("[data-message]").trigger("click");
  await flushPromises();
  expect(wrapper.text()).toContain("Read notice");
  expect(wrapper.text()).toContain("Receipt");
});
