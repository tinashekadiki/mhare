// Author: Tinashe K
import { describe, expect, it } from "vitest";
import { contextualHelpDestination } from "../../utils/business-help";
describe("Contextual business process help", () => {
  it("prefers an exact workspace and recognises private detail routes without copying their identifiers", () => {
    expect(contextualHelpDestination("staff", "/operations/application-types/")).toBe(
      "/help?topic=intakes#routes",
    );
    expect(contextualHelpDestination("staff", "/operations/academic-calendar/intakes/new")).toBe(
      "/help?topic=intakes#intake",
    );
    expect(contextualHelpDestination("applicant", "/references/private-invite")).toBe(
      "/help?topic=references#respond",
    );
    expect(contextualHelpDestination("student", "/events/published-item")).toBe(
      "/help?topic=public-information#read",
    );
  });
  it("falls back to the directory for unrelated paths and keeps audiences separate", () => {
    expect(contextualHelpDestination("applicant", "/operations/application-types")).toBe("/help");
    expect(contextualHelpDestination("student", "/help")).toBe("/help");
    expect(contextualHelpDestination("student", "/")).toBe("/help?topic=public-information#read");
    expect(contextualHelpDestination("staff", "/operations/finance-accounts")).toBe(
      "/help?topic=finance#accounts",
    );
  });
});
