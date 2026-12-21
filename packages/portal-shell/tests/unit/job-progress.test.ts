// Author: Tinashe K
import { mount } from "@vue/test-utils";
import { expect, it, vi } from "vitest";
import JobProgress from "../../components/feedback/EmhareJobProgress.vue";

const render = (state: string, props = {}) =>
  mount(JobProgress, {
    props: { state, title: "Calculating marks", ...props },
    global: { stubs: { UIcon: true } },
  });
it("announces queued and indeterminate work without inventing a percentage", async () => {
  const view = render("idle");
  expect(view.text()).toBe("");
  await view.setProps({ state: "QUEUED" });
  expect(view.get('[role="status"]').text()).toContain("Queued");
  expect(view.get('[role="progressbar"]').attributes("aria-valuenow")).toBeUndefined();
  await view.setProps({ state: "RUNNING", total: 0, completed: 1 });
  expect(view.text()).toContain("In progress");
  expect(view.text()).not.toContain("%");
  expect(view.find("button").exists()).toBe(false);
});
it("shows measured progress, safely clamped, and dismisses completion", async () => {
  const onDismiss = vi.fn();
  const view = render("running", { total: 4, completed: 1, detail: "Processing marks", onDismiss });
  expect(view.get('[role="progressbar"]').attributes("aria-valuenow")).toBe("25");
  expect(view.text()).toContain("Processing marks");
  await view.setProps({ completed: 5 });
  expect(view.text()).toContain("100%");
  await view.setProps({ completed: -1 });
  expect(view.text()).toContain("0%");
  for (const state of ["COMPLETED", "succeeded"]) {
    await view.setProps({ state });
    expect(view.text()).toContain("Complete");
    expect(view.find('[role="progressbar"]').exists()).toBe(false);
  }
  await view.get("button").trigger("click");
  expect(onDismiss).toHaveBeenCalledOnce();
});
it("only offers an explicit retry for failed work and never submits a form", async () => {
  const onRetry = vi.fn();
  const view = render("FAILED", { onRetry });
  expect(view.get('[role="alert"]').text()).toContain("Failed");
  expect(view.get("button").attributes("type")).toBe("button");
  await view.get("button").trigger("click");
  expect(onRetry).toHaveBeenCalledOnce();
  await view.setProps({ state: "" });
  expect(view.text()).toBe("");
  expect(render("failed").find("button").exists()).toBe(false);
});
it("keeps incomplete or invalid measurements indeterminate", async () => {
  const view = render("pending");
  expect(view.text()).toContain("Queued");
  for (const props of [
    { total: -1, completed: 1 },
    { total: Infinity, completed: 1 },
    { total: 4, completed: undefined },
    { total: 4, completed: NaN },
  ]) {
    await view.setProps(props);
    expect(view.get('[role="progressbar"]').attributes("aria-valuenow")).toBeUndefined();
  }
});
it("announces expired results and clears the error after recovery", async () => {
  const view = render("expired", { detail: "Generate this report again." });
  expect(view.get('[role="alert"]').text()).toContain("Generate this report again.");
  await view.setProps({ state: "error" });
  expect(view.get('[role="alert"]').text()).toContain("Failed");
  await view.setProps({ state: "success", detail: "" });
  expect(view.get('[role="status"]').text()).toContain("Complete");
  expect(view.find('[role="alert"]').exists()).toBe(false);
});
