// Author: Tinashe K
import { it, expect } from "vitest";
import {
  formatNationalId,
  validNationalId,
  applicantDisplayNumber,
} from "../../utils/applicant-identity";
it.each([
  ["", ""],
  ["6", "6"],
  ["631", "63-1"],
  ["63123456a", "63-123456-A"],
  ["631234567b02", "63-1234567-B-02"],
  ["63 123456 f 12", "63-123456-F-12"],
])("formats %s as %s", (value, expected) => expect(formatNationalId(value)).toBe(expected));
it.each(["63-123456-A-01", "63-1234567-B-12"])("accepts %s", (value) =>
  expect(validNationalId(value)).toBe(true),
);
it.each(["63-12345-A-12", "63-12345678-A-12", "63-123456-2-12", "a123456789", "63-123456-A-123"])(
  "rejects %s",
  (value) => expect(validNationalId(formatNationalId(value))).toBe(false),
);
it("shows only the application number, even for historical or missing references", () => {
  expect(applicantDisplayNumber({ applicantNumber: "INTERNAL" })).toBe("");
  expect(
    applicantDisplayNumber({ applicationNumber: "A2700001", applicantNumber: "A001234" }),
  ).toBe("A2700001");
  expect(applicantDisplayNumber({ applicationNumber: "EMH-OLD", applicantNumber: "A001234" })).toBe(
    "EMH-OLD",
  );
  expect(applicantDisplayNumber({ applicationNumber: "", applicantNumber: "INTERNAL" })).toBe("");
});
