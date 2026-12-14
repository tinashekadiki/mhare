// Author: Tinashe K
import { expect, it } from "vitest";
import {
  compactWorkflowAction,
  compactWorkflowActions,
} from "../../utils/compact-register-actions";

it("matches Finance actions to both the selected record state and the user's permission", () => {
  const permissions = ["FINANCE_FEE_STRUCTURE_APPROVE"];
  expect(
    compactWorkflowActions("fee-structures", { Status: "ACTIVE" }, (code) =>
      permissions.includes(code),
    ).map(({ label }) => label),
  ).toEqual(["Retire"]);
  expect(compactWorkflowActions("fee-structures", { Status: "DRAFT" }, () => false)).toEqual([]);
});

it("shows document actions for the selected record's current lifecycle", () => {
  const can = () => true;
  expect(
    compactWorkflowActions("official-documents", { Status: "STORED" }, can).map(
      ({ label }) => label,
    ),
  ).toEqual(["Open document"]);
  expect(
    compactWorkflowActions(
      "official-documents",
      { Status: "FAILED", "Retry available": "true" },
      can,
    ).map(({ label }) => label),
  ).toEqual(["Retry generation"]);
  expect(
    compactWorkflowActions("uploaded-documents", { "Review available": "true" }, can).map(
      ({ label }) => label,
    ),
  ).toEqual(["Open evidence", "Review decision"]);
});

it("does not resolve a workflow action for an unknown register", () => {
  expect(compactWorkflowAction("constructor", "approve")).toBeUndefined();
});

it("shows registration rejection for academic reviewers and hides management-only actions", () => {
  const canReview = (code: string) => code === "STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW";
  expect(
    compactWorkflowActions(
      "student-registrations",
      { Status: "SUBMITTED", "Finance clearance requested": "true" },
      canReview,
    ).map(({ id }) => id),
  ).toEqual(["reject"]);
});
