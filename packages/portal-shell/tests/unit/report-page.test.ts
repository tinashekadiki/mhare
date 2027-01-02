// Author: Tinashe K
import { mount } from "@vue/test-utils";
import { describe, expect, it } from "vitest";
import ReportPage from "../../components/reports/EmhareReportPage.vue";
import { reportFormats, reportPhase, reportHome } from "../../utils/report-downloads";
describe("Generate then preview then download", () => {
  it("starts only on demand with no format selector before preview", async () => {
    const view = mount(ReportPage, {
      props: { action: "Generate", disabled: true },
      slots: { filters: "Scope" },
      global: {
        stubs: {
          UButton: { props: ["label"], template: "<button>{{label}}</button>" },
          UAlert: true,
        },
      },
    });
    expect(view.text()).toContain("Scope");
    expect(view.get('[aria-current="step"]').text()).toContain("Generate");
    expect(view.find("select").exists()).toBe(false);
    expect(view.get("button").attributes("disabled")).toBeDefined();
    await view.setProps({ disabled: false });
    await view.get("button").trigger("click");
    expect(view.emitted("generate")).toHaveLength(1);
    await view.setProps({ loading: true });
    expect(view.get("button").attributes("disabled")).toBeDefined();
    await view.setProps({ plain: true });
    expect(view.find("button").exists()).toBe(false);
  });
  it("maps only confirmed progress and the three download types", () => {
    expect(reportFormats.map((item) => item.label)).toEqual(["CSV", "Excel", "PDF"]);
    expect(["QUEUED", "RUNNING", "SUCCEEDED", "FAILED", "unknown"].map(reportPhase)).toEqual([
      "queued",
      "running",
      "preview",
      "failed",
      "starting",
    ]);
  });
  it.each([
    ["overview", "balances", "module-reports/finance?report=balances"],
    ["overview", "payments", "module-reports/finance?report=payments"],
    ["overview", "core", "module-reports/core"],
    ["reports", "detailed", "admissions-reports/applicant-registers"],
    ["reports", "selection", "admissions/faculty-selection"],
    ["reports", "outcomes", "admissions/outcomes-report"],
    ["reports", "OFFER_LETTERS", "admissions-reports/offer-letters"],
    ["registration", "CLASS_LIST", "registration-reports"],
  ] as const)("returns to %s %s filters", (source, code, path) =>
    expect(reportHome(source, code)).toBe("/operations/" + path),
  );
});
