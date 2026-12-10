// Author: Tinashe K
import { mount } from "@vue/test-utils";
import { defineComponent } from "vue";
import { describe, expect, it } from "vitest";
import HelpCentre from "../../components/domain/EmhareBusinessHelp.vue";
import topicsJson from "../../../../services/documents-reporting-service/src/main/resources/handbook/business-help.json";
import type { BusinessHelpTopic } from "../../utils/business-help";
const topics: BusinessHelpTopic[] = topicsJson;

const link = defineComponent({ props: ["to"], template: '<a :href="to"><slot /></a>' });
function render(audience: "staff" | "student" | "applicant" = "staff", topicId = "") {
  return mount(HelpCentre, {
    props: { catalogue: topics, illustrations: {}, audience, topicId, portalBase: "/mhare/staff/" },
    global: { stubs: { NuxtLink: link } },
  });
}
describe("Business process help", () => {
  it("organises staff help by topic and searches individual tasks across topics", async () => {
    const page = render();
    expect(page.findAll("[data-help-topic]")).toHaveLength(topics.length);
    const search = page.get('input[type="search"]');
    await search.setValue("  INTAKE   programme ");
    expect(page.text()).toContain("Create an intake and select its programmes");
    expect(page.get('[href="/help?topic=intakes#intake"]').text()).toContain("Create an intake");
    await search.setValue("not-a-business-process");
    expect(page.text()).toContain("No matching processes");
    await page.get("button").trigger("click");
    expect(page.findAll("[data-help-topic]")).toHaveLength(topics.length);
  });
  it("shows the steps, completion check, owner and illustrated guides for a deep link", () => {
    const page = render("staff", "intakes");
    expect(page.get("h1").text()).toBe("Intakes and application routes");
    expect(page.get("#intake ol").findAll("li")).toHaveLength(2);
    expect(page.get("#intake").text()).toContain("Reopen the draft");
    expect(page.text()).toContain("Admissions setup");
    expect(
      page.get('[href="/help?asset=intake-setup-guide/guide.html#large-catalogue"]').text(),
    ).toContain("large catalogue");
    expect(page.get('#intake [href="/operations/academic-calendar"]').text()).toContain(
      "Open workspace",
    );
    expect(page.find('input[type="search"]').exists()).toBe(false);
  });
  it("gives applicants and students only the relevant topics and preserves referee privacy", async () => {
    const applicant = render("applicant");
    expect(applicant.findAll("[data-help-topic]")).toHaveLength(
      topics.filter((t) => t.audience === "applicant").length,
    );
    expect(applicant.text()).toContain("Confidential references");
    await applicant.setProps({ topicId: "references" });
    expect(applicant.get("#respond img").attributes("alt")).toContain(
      "Synthetic referee assessment",
    );
    expect(applicant.get("#respond").text()).not.toContain("Open workspace");
    await applicant.setProps({ topicId: "intakes" });
    expect(applicant.text()).toContain("This topic is unavailable in this portal");
    const student = render("student", "student-services");
    expect(student.get("#self-registration").text()).toContain("electives");
    const staff = render("staff", "references");
    expect(staff.get("#nominate").text()).not.toContain("Open workspace");
    expect(staff.get('#nominate a[href="#process-list"]').text()).toBe("Back to contents");
    expect(
      render("staff", "academic-setup")
        .get('[href="/help?asset=college-setup-guide/guide.html"]')
        .text(),
    ).toContain("College setup");
  });
});
