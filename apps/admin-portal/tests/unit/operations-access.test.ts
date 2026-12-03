// Author: Tinashe K

import { ref } from "vue";
import { beforeEach, describe, expect, it, vi } from "vitest";

const permissions = ref<string[]>([]);
const roles = ref<string[]>([]);
const isSystemAdministrator = ref(false);

vi.stubGlobal("useEmhareAuth", () => ({
  isSystemAdministrator,
  hasPermission: (code: string) => permissions.value.includes(code),
  hasPermissionPrefix: (prefix: string) =>
    permissions.value.some((code) => code.startsWith(prefix)),
  hasRole: (code: string) => roles.value.includes(code),
}));

const { useOperationsAccess } = await import("../../composables/useOperationsAccess");

const coreItems = [
  { label: "Core overview", to: "/operations/dashboard/core" },
  { label: "Core Identity", to: "/operations/core" },
  { label: "Roles and access", to: "/operations/authorization" },
];

const financeItems = [
  { to: "/operations/dashboard/finance" },
  { to: "/operations/finance-fees" },
  { to: "/operations/finance-billing" },
  { to: "/operations/finance-collections" },
  { to: "/operations/finance-corrections" },
  { to: "/operations/finance-accounts" },
  { to: "/operations/finance-clearance-policies" },
];

const studentRecordsItems = [
  { to: "/operations/dashboard/student-records" },
  { to: "/operations/student-conversions" },
  { to: "/operations/students" },
  { to: "/operations/student-registrations" },
  { to: "/operations/registration-governance" },
  { to: "/operations/registration-changes" },
  { to: "/operations/registration-reports" },
];

describe("useOperationsAccess", () => {
  beforeEach(() => {
    isSystemAdministrator.value = false;
    roles.value = ["ADMISSIONS_OFFICER"];
    permissions.value = ["ADMISSIONS_APPLICATION_REVIEW", "ADMISSIONS_OFFER_MANAGE"];
  });

  it("shows an Admissions Officer only the Core pages their permissions can load", () => {
    const access = useOperationsAccess();

    expect(access.visibleItems("Core and Identity", coreItems).map((item) => item.label)).toEqual([
      "Core Identity",
    ]);
    expect(access.canAccessDashboardModule("core", "/operations/dashboard/core")).toBe(false);
    expect(access.canAccessDashboardModule("admissions", "/operations/admissions-dashboard")).toBe(
      true,
    );
    expect(access.visibleItems("Finance", [{ to: "/operations/finance" }])).toEqual([]);
  });

  it("shows Core overview and Roles and access once the backing permissions are granted", () => {
    permissions.value = [...permissions.value, "CORE_AUDIT_READ", "CORE_AUTHORIZATION_ASSIGN"];
    const access = useOperationsAccess();

    expect(access.visibleItems("Core and Identity", coreItems)).toHaveLength(3);
    expect(access.canAccessDashboardModule("core", "/operations/dashboard/core")).toBe(true);
  });

  it("shows a fee-structure grantee only the Fee catalogue page in Finance", () => {
    permissions.value = [...permissions.value, "FINANCE_FEE_STRUCTURE_READ"];
    const access = useOperationsAccess();

    expect(access.visibleItems("Finance", financeItems).map((item) => item.to)).toEqual([
      "/operations/finance-fees",
    ]);
  });

  it("keeps every Finance page for a Finance officer's permissions", () => {
    roles.value = ["FINANCE_OFFICER"];
    permissions.value = [
      "FINANCE_FEE_CATALOGUE_READ",
      "FINANCE_BILLING_READ",
      "FINANCE_COLLECTIONS_READ",
      "FINANCE_STUDENT_ACCOUNT_READ",
      "FINANCE_CLEARANCE_POLICY_READ",
    ];
    const access = useOperationsAccess();

    expect(access.visibleItems("Finance", financeItems)).toHaveLength(financeItems.length);
  });

  it("shows a faculty reviewer the case pages but not Admissions setup", () => {
    roles.value = ["ACADEMIC_UNIT_STAFF"];
    permissions.value = [
      "ADMISSIONS_APPLICATION_REVIEW",
      "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
      "CORE_WORKFLOW_TASK",
    ];
    const access = useOperationsAccess();

    expect(
      access
        .visibleItems("Admissions", [
          { to: "/operations/admissions-dashboard" },
          { to: "/operations/admissions" },
          { to: "/operations/application-types" },
          { to: "/operations/programme-requirements" },
          { to: "/operations/applicants" },
          { to: "/operations/admissions-reports" },
        ])
        .map((item) => item.to),
    ).toEqual([
      "/operations/admissions-dashboard",
      "/operations/admissions",
      "/operations/applicants",
      "/operations/admissions-reports",
    ]);
  });

  it("shows a student-profile reader only the Student register in Student Records", () => {
    permissions.value = [...permissions.value, "STUDENT_RECORDS_PROFILE_READ"];
    const access = useOperationsAccess();

    expect(access.visibleItems("Student Records and Registration", studentRecordsItems)).toEqual([
      { to: "/operations/students" },
    ]);
    expect(
      access.canAccessDashboardModule("student-records", "/operations/dashboard/student-records"),
    ).toBe(false);
  });

  it("keeps every Student Records page for a Registry officer's permissions", () => {
    permissions.value = [
      "STUDENT_RECORDS_CONVERSION_MANAGE",
      "STUDENT_RECORDS_PROFILE_READ",
      "STUDENT_RECORDS_REGISTRATION_MANAGE",
      "STUDENT_RECORDS_REGISTRATION_WINDOW_MANAGE",
      "STUDENT_RECORDS_AMENDMENT_APPROVE",
      "STUDENT_RECORDS_REPORT_READ",
    ];
    const access = useOperationsAccess();

    expect(access.visibleItems("Student Records and Registration", studentRecordsItems)).toEqual(
      studentRecordsItems,
    );
  });

  it("shows a system administrator everything", () => {
    isSystemAdministrator.value = true;
    permissions.value = [];
    const access = useOperationsAccess();

    expect(access.visibleItems("Core and Identity", coreItems)).toHaveLength(3);
    expect(access.visibleItems("Finance", [{ to: "/operations/finance" }])).toHaveLength(1);
  });
});
