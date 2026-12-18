// Author: Tinashe K
import { flushPromises, mount } from "@vue/test-utils";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import AdmissionsTasks from "../../components/domain/admissions/EmhareAdmissionsWorkflowTasks.vue";
import { operationalContext, clickButton } from "../../../../tests/unit/support/operational-page";
import { registerStubs, RegisterTable } from "../../../../tests/unit/support/register-page";

describe("Admissions tasks in Identity", () => {
  let context: ReturnType<typeof operationalContext>;
  const wrappers: ReturnType<typeof mount>[] = [];
  const taskPage = (applicationNumber = "APP-001", page = 0) => ({
    content: [
      {
        applicationId: applicationNumber,
        applicationNumber,
        applicantName: "Tariro Moyo",
        programmeCode: "BSC",
        programmeName: "Science",
        stage: "ACADEMIC_REVIEW",
        blockers: [],
      },
    ],
    page,
    size: 10,
    totalElements: 24,
    totalPages: 3,
  });
  async function render() {
    const wrapper = mount(AdmissionsTasks, { global: { stubs: registerStubs } });
    wrappers.push(wrapper);
    await flushPromises();
    return wrapper;
  }
  beforeEach(() => {
    context = operationalContext();
    context.request.mockResolvedValue(taskPage());
  });
  afterEach(() => {
    wrappers.splice(0).forEach((wrapper) => wrapper.unmount());
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });
  it("loads only a server page and links the assigned application to its canonical workspace", async () => {
    const wrapper = await render();
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/workflow-tasks?page=0&size=25&search=",
    );
    expect(wrapper.getComponent(RegisterTable).props("total")).toBe(24);
    expect(wrapper.text()).toContain("Tariro Moyo");
    expect(wrapper.get("a").attributes("href")).toBe("/operations/admissions/APP-001");
    context.request.mockResolvedValue(taskPage("APP-011", 1));
    await clickButton(wrapper, "Next page");
    expect(context.request).toHaveBeenLastCalledWith(
      "/api/admissions/workflow-tasks?page=1&size=25&search=",
    );
    expect(wrapper.text()).toContain("APP-011");
    expect(wrapper.text()).not.toContain("APP-001");
  });
  it("resets pagination for search and page-size changes", async () => {
    const wrapper = await render();
    await clickButton(wrapper, "Next page");
    await wrapper.get('input[aria-label="Search records"]').setValue("Moyo & Co");
    await flushPromises();
    expect(context.request).toHaveBeenLastCalledWith(
      "/api/admissions/workflow-tasks?page=0&size=25&search=Moyo+%26+Co",
    );
    const table = wrapper.getComponent(RegisterTable);
    table.vm.$emit("update:state", { ...table.props("state"), page: 3, pageSize: 50 });
    await flushPromises();
    expect(context.request).toHaveBeenLastCalledWith(
      "/api/admissions/workflow-tasks?page=0&size=50&search=Moyo+%26+Co",
    );
  });
  it("clears stale rows on failure and allows refreshing an empty queue", async () => {
    const wrapper = await render();
    context.request.mockRejectedValueOnce(new Error("Service unavailable"));
    await clickButton(wrapper, "Refresh admissions tasks");
    expect(wrapper.text()).not.toContain("APP-001");
    expect(wrapper.getComponent(RegisterTable).attributes("error")).toBe("Service unavailable");
    context.request.mockResolvedValue({
      content: [],
      page: 0,
      size: 10,
      totalElements: 0,
      totalPages: 0,
    });
    await clickButton(wrapper, "Refresh admissions tasks");
    expect(wrapper.getComponent(RegisterTable).props("total")).toBe(0);
    expect(wrapper.getComponent(RegisterTable).attributes("error")).toBe("");
  });
  it("ignores an obsolete response after a newer search", async () => {
    let finishFirst!: (value: ReturnType<typeof taskPage>) => void;
    context.request.mockReturnValueOnce(
      new Promise((resolve) => {
        finishFirst = resolve;
      }),
    );
    const wrapper = await render();
    context.request.mockResolvedValue(taskPage("APP-NEW"));
    await wrapper.get('input[aria-label="Search records"]').setValue("new");
    await flushPromises();
    finishFirst(taskPage("APP-OLD"));
    await flushPromises();
    expect(wrapper.text()).toContain("APP-NEW");
    expect(wrapper.text()).not.toContain("APP-OLD");
  });

  it("ignores obsolete errors and provides a fallback for non-Error failures", async () => {
    let rejectFirst!: (reason: unknown) => void;
    context.request.mockReturnValueOnce(
      new Promise((_, reject) => {
        rejectFirst = reject;
      }),
    );
    const wrapper = await render();
    context.request.mockResolvedValue(taskPage("APP-CURRENT"));
    await clickButton(wrapper, "Refresh admissions tasks");
    rejectFirst(new Error("Obsolete failure"));
    await flushPromises();
    expect(wrapper.text()).toContain("APP-CURRENT");
    expect(wrapper.getComponent(RegisterTable).attributes("error")).toBe("");
    context.request.mockRejectedValueOnce(null);
    wrapper.getComponent(RegisterTable).vm.$emit("update:state", { page: 1, pageSize: 25 });
    await flushPromises();
    expect(context.request).toHaveBeenLastCalledWith(
      "/api/admissions/workflow-tasks?page=0&size=25&search=",
    );
    expect(wrapper.getComponent(RegisterTable).attributes("error")).toBe(
      "Admissions tasks could not be loaded.",
    );
  });
  it("carries column filters and ordering through server paging", async () => {
    const wrapper = await render();
    const table = wrapper.getComponent(RegisterTable);
    await clickButton(wrapper, "Next page");
    table.vm.$emit("update:state", {
      ...table.props("state"),
      filters: [{ key: "programmeName", value: "A & B" }],
      sort: [{ key: "stage", direction: "desc" }],
    });
    await flushPromises();
    expect(context.request).toHaveBeenLastCalledWith(
      "/api/admissions/workflow-tasks?page=0&size=25&search=&sort=stage&direction=desc&filter.programmeName=A+%26+B",
    );
    await clickButton(wrapper, "Next page");
    expect(context.request).toHaveBeenLastCalledWith(
      "/api/admissions/workflow-tasks?page=1&size=25&search=&sort=stage&direction=desc&filter.programmeName=A+%26+B",
    );
  });
});
