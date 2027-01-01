// Author: Tinashe K
import { mount } from "@vue/test-utils";
import { describe, expect, it } from "vitest";
import ReportPage from "../../components/reports/EmhareReportPage.vue";
import { reportFormats, reportPhase } from "../../utils/report-downloads";

describe("shared report generation and preview", () => {
  it("uses confirmed milestones and never claims a failed job finished", async () => {
    const view = mount(ReportPage, {
      props: { phase: "starting" },
      slots: { default: "Sample rows" },
    });
    for (const [state, step] of [
      ["starting", 0],
      ["REQUESTED", 1],
      ["QUEUED", 1],
      ["RUNNING", 2],
      ["GENERATING", 2],
      ["SUCCEEDED", 3],
      ["COMPLETED", 3],
      ["FAILED", 0],
      ["unexpected", 0],
    ] as const) {
      await view.setProps({ phase: reportPhase(state) });
      expect(view.get("progress").attributes("value")).toBe(String(step));
    }
    await view.setProps({ phase: "ready" });
    expect(view.get("progress").attributes("value")).toBe("4");
    expect(view.text()).toContain("Sample rows");
    expect(view.find("button").exists()).toBe(false);
    await view.setProps({ phase: "failed" });
    expect(view.text()).toContain("Failed");
  });

  it("offers every file type and prevents stale exports", async () => {
    const view = mount(ReportPage, {
      props: { phase: "ready", action: "Download", format: "pdf", disabled: true },
      global: {
        stubs: {
          USelect: {
            props: ["items", "modelValue"],
            template:
              "<button @click=\"$emit('update:modelValue','xlsx')\">{{items.map(i=>i.label).join(\",\")}}</button>",
          },
          UButton: { props: ["label"], template: "<button>{{label}}</button>" },
        },
      },
    });
    expect(view.text()).toContain("CSV,Excel,PDF");
    expect(reportFormats.map((f) => f.value)).toEqual(["csv", "xlsx", "pdf"]);
    const button = view.findAll("button")[1]!;
    expect(button.attributes("disabled")).toBeDefined();
    await view.setProps({ disabled: false });
    await view.get("button").trigger("click");
    expect(view.emitted("update:format")).toEqual([["xlsx"]]);
    await button.trigger("click");
    expect(view.emitted("generate")).toHaveLength(1);
    await view.setProps({ phase: "downloading" });
    expect(view.get("progress").attributes("value")).toBe("3");
    expect(button.attributes("disabled")).toBeDefined();
  });
});
