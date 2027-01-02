// Author: Tinashe K

import { existsSync, readFileSync } from "node:fs";
import { resolve } from "node:path";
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

const { useOperationsAccess, ruledNavigationPaths } =
  await import("../../composables/useOperationsAccess");

/** The dashboard layout, whether tests run from the repository root or the admin portal. */
function dashboardLayoutPath() {
  const fromPortal = resolve("layouts/dashboard.vue");
  return existsSync(fromPortal) ? fromPortal : resolve("apps/admin-portal/layouts/dashboard.vue");
}

/** Every page linked from the admin sidebar, read from the dashboard layout. */
const sidebarPaths = [
  ...readFileSync(dashboardLayoutPath(), "utf8")
    .split("const quickActions")[0]!
    .matchAll(/to: "(\/operations\/[^"]+)"/g),
].map((match) => match[1] ?? "");

const coreItems = [
  { label: "Core overview", to: "/operations/dashboard/core" },
  { label: "Core Identity", to: "/operations/core" },
  { label: "Roles & Permissions", to: "/operations/authorization" },
];

const financeItems = [
  { to: "/operations/dashboard/finance" },
  { to: "/operations/finance-fees" },
  { to: "/operations/finance-defaults" },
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

  it.each([
    "ADMISSIONS_CHOICE_CHANGE_DECIDE",
    "ADMISSIONS_APPLICATION_WITHDRAW",
    "ADMISSIONS_DECISION_CORRECTION_APPROVE",
  ])("shows the workflow queue for the assigned case duty %s", (capability) => {
    permissions.value = ["ADMISSIONS_CASE_READ", capability];
    const access = useOperationsAccess();
    expect(access.visibleItems("Core and Identity", coreItems).map((item) => item.label)).toEqual([
      "Core Identity",
    ]);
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

  it("keeps the role approval workspace available to an approver without user access", () => {
    permissions.value = ["CORE_AUTHORIZATION_APPROVE"];
    const access = useOperationsAccess();
    expect(access.visibleItems("Core and Identity", coreItems).map((item) => item.label)).toEqual([
      "Roles & Permissions",
    ]);
    permissions.value = ["CORE_ROLE_ASSIGN"];
    expect(access.visibleItems("Core and Identity", coreItems)).toEqual([]);
  });

  it("shows Core overview and Roles & Permissions once the backing permissions are granted", () => {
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
      "FINANCE_PAYMENT_DEFAULTS_MANAGE",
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
          { to: "/operations/admissions-defaults" },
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

  it("gives every sidebar page a permission rule", () => {
    expect(sidebarPaths.length).toBeGreaterThan(40);
    expect(sidebarPaths.filter((path) => !ruledNavigationPaths.includes(path))).toEqual([]);
  });

  it("does not open a module for a legacy role code without its permissions", () => {
    roles.value = ["EXAMS_OFFICER", "ACADEMIC_ADMIN", "DINING_OFFICER"];
    permissions.value = [];
    const access = useOperationsAccess();

    expect(access.canAccessNavigationGroup("Exams and Timetabling")).toBe(false);
    expect(access.canAccessNavigationGroup("Academic Setup")).toBe(false);
    expect(access.visibleItems("Dining", [{ to: "/operations/dining" }])).toEqual([]);
  });

  it("shows only the page a single granted permission can load", () => {
    permissions.value = ["EXAMS_INVIGILATION_READ", "ASSESSMENT_RESULTS_GRADING_READ"];
    const access = useOperationsAccess();

    expect(
      access
        .visibleItems("Exams and Timetabling", [
          { to: "/operations/dashboard/exams-timetabling" },
          { to: "/operations/exam-setup" },
          { to: "/operations/exam-timetables" },
          { to: "/operations/exam-invigilation" },
        ])
        .map((item) => item.to),
    ).toEqual(["/operations/dashboard/exams-timetabling", "/operations/exam-invigilation"]);
    expect(
      access
        .visibleItems("Teaching and Assessment", [
          { to: "/operations/assessment-schemes" },
          { to: "/operations/grading-schemes" },
          { to: "/operations/result-batches" },
        ])
        .map((item) => item.to),
    ).toEqual(["/operations/grading-schemes"]);
  });

  it("opens Academic Setup pages from their manage permissions", () => {
    permissions.value = ["ACADEMIC_SETUP_PROGRAMME_CREATE", "ACADEMIC_REGISTRATION_RULE_READ"];
    const access = useOperationsAccess();

    expect(
      access
        .visibleItems("Academic Setup", [
          { to: "/operations/academic-structure" },
          { to: "/operations/programmes" },
          { to: "/operations/modules" },
          { to: "/operations/academic-registration-rules" },
        ])
        .map((item) => item.to),
    ).toEqual([
      "/operations/academic-structure",
      "/operations/programmes",
      "/operations/academic-registration-rules",
    ]);
  });

  it.each([
    "ACADEMIC_SETUP_MODULE_CREATE",
    "ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE",
    "ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE",
  ])("lets catalogue creators reach the academic unit context with %s", (capability) => {
    permissions.value = [capability];
    const access = useOperationsAccess();
    expect(access.canAccessNavigationItem("/operations/academic-structure")).toBe(true);
    expect(sidebarPaths).not.toContain("/operations/catalogue-imports");
  });

  it("lets version creators reach the curriculum form from a programme", () => {
    permissions.value = ["ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE"];
    expect(useOperationsAccess().canAccessNavigationItem("/operations/curriculum")).toBe(true);
  });

  it("applies a page's rule to its sub-pages", () => {
    permissions.value = ["ADMISSIONS_APPLICATION_REVIEW"];
    const access = useOperationsAccess();

    expect(access.canAccessNavigationItem("/operations/admissions/case-1")).toBe(true);
    expect(access.canAccessNavigationItem("/operations/programme-requirements/rule-1")).toBe(false);
  });

  it("shows a system administrator everything", () => {
    isSystemAdministrator.value = true;
    permissions.value = [];
    const access = useOperationsAccess();

    expect(access.visibleItems("Core and Identity", coreItems)).toHaveLength(3);
    expect(access.visibleItems("Finance", [{ to: "/operations/finance" }])).toHaveLength(1);
  });
  it("puts outcomes next to selection for Admissions case readers", () => {
    const tab = "/operations/admissions/outcomes-report";
    expect(sidebarPaths[sidebarPaths.indexOf("/operations/admissions/faculty-selection") + 1]).toBe(
      tab,
    );
    const access = useOperationsAccess();
    for (const code of ["ADMISSIONS_APPLICATION_REVIEW", "ADMISSIONS_CASE_READ"]) {
      permissions.value = [code];
      expect(access.canAccessNavigationItem(tab)).toBe(true);
    }
    for (const code of ["ADMISSIONS_ACADEMIC_UNIT_RECOMMEND", "ADMISSIONS_RESEARCH_CASE_READ"]) {
      permissions.value = [code];
      expect(access.canAccessNavigationItem(tab)).toBe(false);
    }
  });
  it("shows the faculty tab only to permitted reviewers and case readers", () => {
    const tab = "/operations/admissions/faculty-selection";
    expect(sidebarPaths).toContain(tab);
    const access = useOperationsAccess();
    permissions.value = ["ADMISSIONS_RESEARCH_CASE_READ"];
    expect(access.canAccessNavigationItem(tab)).toBe(false);
    for (const code of [
      "ADMISSIONS_CASE_READ",
      "ADMISSIONS_APPLICATION_REVIEW",
      "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
    ]) {
      permissions.value = [code];
      expect(access.canAccessNavigationItem(tab)).toBe(true);
    }
  });
});

it.each(["DEPARTMENT_DECIDE", "FACULTY_DECIDE", "CREDIT_EVALUATE", "EXECUTE"])(
  "opens the registration changes workspace for a transfer checker with %s",
  (stage) => {
    permissions.value = ["STUDENT_RECORDS_TRANSFER_READ", "STUDENT_RECORDS_TRANSFER_" + stage];
    expect(useOperationsAccess().canAccessNavigationItem("/operations/registration-changes")).toBe(
      true,
    );
  },
);
