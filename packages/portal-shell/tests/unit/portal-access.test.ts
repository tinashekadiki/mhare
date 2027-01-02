// Author: Tinashe K
import { describe, expect, it } from "vitest";
import { assignedPortal, priorStudy, applicationPaths } from "../../utils/portal-access";

describe("exclusive access and further studies", () => {
  it.each([
    ["APPLICANT", "applicant"],
    ["STUDENT", "student"],
    ["ADMIN", "staff"],
    ["NONE", null],
    ["other", null],
    [undefined, null],
  ])("resolves %s", (value, expected) => {
    expect(assignedPortal(value)).toBe(expected);
  });
  it("keeps all admission links within the current portal", () => {
    expect(applicationPaths(true)).toEqual({
      home: "/student/admissions",
      applications: "/student/admissions/applications",
    });
    expect(applicationPaths(false)).toEqual({ home: "/", applications: "/applications" });
  });
  it("prefills only verified personal history", () => {
    expect(priorStudy()).toMatchObject({ previouslyStudiedAtUz: false, registrationNumber: "" });
    expect(priorStudy({ eligible: true, studentNumber: "R270123A", completed: [] })).toMatchObject({
      registrationNumber: "R270123A",
      enrolmentStartedOn: "",
    });
    expect(
      priorStudy({
        eligible: true,
        studentNumber: "R270123A",
        completed: [
          { code: "BSC", name: "Science", startedOn: "2027-01-01", endedOn: "2030-12-01" },
        ],
      }),
    ).toMatchObject({
      previouslyStudiedAtUz: true,
      enrolmentStartedOn: "2027-01-01",
      enrolmentEndedOn: "2030-12-01",
    });
  });
});
