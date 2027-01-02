import { catalogueImportPermissions } from "../utils/academic-catalogue-import";
// Author: Tinashe K
// Which operations modules the signed-in staff member may see. Shared by the sidebar and the
// Operations dashboard so both hide the same modules.

export const admissionsTaskPermissions = [
  "ADMISSIONS_APPLICATION_REVIEW",
  "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
  "ADMISSIONS_DECISION_MAKE",
  "ADMISSIONS_CHOICE_CHANGE_DECIDE",
  "ADMISSIONS_APPLICATION_WITHDRAW",
  "ADMISSIONS_DECISION_CORRECTION_APPROVE",
];

const coreIdentityPermissions = [
  "CORE_INSTITUTION_MANAGE",
  "CORE_USER_MANAGE",
  "ADMISSIONS_SETUP_MANAGE",
  "CORE_REFERENCE_MANAGE",
  "CORE_AUDIT_READ",
  "CORE_WORKFLOW_MANAGE",
  "CORE_WORKFLOW_TASK",
  ...admissionsTaskPermissions,
];
const authorizationPermissions = [
  "CORE_AUTHORIZATION_ROLE_MANAGE",
  "CORE_AUTHORIZATION_ASSIGN",
  "CORE_AUTHORIZATION_APPROVE",
  "CORE_AUTHORIZATION_SYNC",
];
/**
 * Permission prefixes that open each sidebar group. Access follows the permissions of the user's
 * published roles (ADR-0023), never legacy realm role codes, so the sidebar changes when an
 * administrator changes a role.
 */
const navigationPermissionPrefixesByGroupLabel: Record<string, string[]> = {
  "Academic Setup": ["ACADEMIC_SETUP_", "ACADEMIC_REGISTRATION_RULE_"],
  Admissions: ["ADMISSIONS_"],
  Finance: ["FINANCE_"],
  "Student Records and Registration": ["STUDENT_RECORDS_"],
  "Teaching and Assessment": ["ASSESSMENT_RESULTS_"],
  "Exams and Timetabling": ["EXAMS_"],
  Accommodation: ["ACCOMMODATION_"],
  Dining: ["DINING_"],
  "Documents and Reporting": ["DOCUMENTS_"],
  Notifications: ["NOTIFICATIONS_"],
  Communications: ["COMMUNICATIONS_"],
};

/**
 * The permissions behind each sidebar page's data: the user needs one of the listed permissions
 * or a permission starting with one of the prefixes. Each rule mirrors the @RequiresPermission of
 * the endpoints the page loads. Academic Setup reads are public, so its pages need the matching
 * manage permissions. Every sidebar page needs a rule (enforced by operations-access.test.ts).
 */
type PageAccessRule = { permissions?: string[]; permissionPrefixes?: string[] };
const pageAccessByNavigationPath: Record<string, PageAccessRule> = {
  // GET /api/core/reports/overview
  "/operations/dashboard/core": { permissions: ["CORE_AUDIT_READ"] },
  // Core Identity workspace: users, roles, reference data, audit and workflow tasks.
  "/operations/core": { permissions: coreIdentityPermissions },
  // GET /api/core/authorization/**
  "/operations/authorization": { permissions: authorizationPermissions },
  // Admissions: setup pages need setup rights; case pages need review (or faculty recommendation).
  "/operations/admissions-dashboard": { permissions: ["ADMISSIONS_APPLICATION_REVIEW"] },
  "/operations/admissions": {
    permissions: [
      "ADMISSIONS_RESEARCH_CASE_READ",
      "ADMISSIONS_CASE_READ",
      "ADMISSIONS_APPLICATION_REVIEW",
      "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
    ],
  },
  "/operations/admissions/faculty-selection": {
    permissions: [
      "ADMISSIONS_CASE_READ",
      "ADMISSIONS_APPLICATION_REVIEW",
      "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
    ],
  },
  "/operations/admissions/accepted-students": {
    permissions: ["ADMISSIONS_CASE_READ", "ADMISSIONS_APPLICATION_REVIEW"],
  },
  "/operations/admissions/outcomes-report": {
    permissions: ["ADMISSIONS_CASE_READ", "ADMISSIONS_APPLICATION_REVIEW"],
  },
  "/operations/admissions-defaults": { permissions: ["ADMISSIONS_SETUP_MANAGE"] },
  "/operations/application-types": { permissions: ["ADMISSIONS_SETUP_MANAGE"] },
  "/operations/programme-requirements": { permissions: ["ADMISSIONS_SETUP_MANAGE"] },
  "/operations/applicants": {
    permissions: ["ADMISSIONS_CASE_READ", "ADMISSIONS_APPLICATION_REVIEW"],
  },
  "/operations/admissions-reports": {
    permissions: [
      "ADMISSIONS_APPLICATION_REVIEW",
      "ADMISSIONS_REPORT_APPLICATION_DEMAND_READ",
      "ADMISSIONS_REPORT_EXECUTIVE_STATISTICS_READ",
      "ADMISSIONS_REPORT_APPLICANT_REGISTERS_READ",
      "ADMISSIONS_REPORT_SPECIAL_CATEGORY_REGISTERS_READ",
      "ADMISSIONS_REPORT_SELECTION_SCHEDULES_READ",
      "ADMISSIONS_REPORT_INTAKE_MOVEMENTS_READ",
      "ADMISSIONS_REPORT_ADMISSIONS_ANALYSIS_READ",
      "ADMISSIONS_REPORT_OFFER_LETTERS_READ",
      "ADMISSIONS_REPORT_PAYMENTS_RECEIVED_READ",
    ],
  },
  // Finance pages need the permissions behind the data they load (ADR-0023). A system
  // administrator grants any of these to a role in "Roles & Permissions".
  "/operations/module-reports/finance": {
    permissions: ["FINANCE_STUDENT_ACCOUNT_READ", "FINANCE_COLLECTIONS_READ"],
  },
  "/operations/dashboard/finance": {
    permissions: ["FINANCE_FEE_CATALOGUE_READ", "FINANCE_BILLING_READ", "FINANCE_COLLECTIONS_READ"],
  },
  "/operations/finance-defaults": { permissions: ["FINANCE_PAYMENT_DEFAULTS_MANAGE"] },
  "/operations/finance-fees": {
    permissions: [
      "FINANCE_FEE_STRUCTURE_READ",
      "FINANCE_FEE_CATALOGUE_READ",
      "FINANCE_STUDENT_DISCOUNT_READ",
    ],
  },
  "/operations/finance-billing": { permissions: ["FINANCE_BILLING_READ"] },
  "/operations/application-fee-payments": { permissions: ["FINANCE_APPLICATION_PAYMENT_READ"] },
  "/operations/finance-collections": { permissions: ["FINANCE_COLLECTIONS_READ"] },
  "/operations/finance-corrections": { permissions: ["FINANCE_COLLECTIONS_READ"] },
  "/operations/finance-accounts": { permissions: ["FINANCE_STUDENT_ACCOUNT_READ"] },
  "/operations/finance-clearance-policies": { permissions: ["FINANCE_CLEARANCE_POLICY_READ"] },
  // Student Records pages: bundled roles from other areas hold only student profile reads, so
  // each page needs the permissions behind its own data.
  "/operations/dashboard/student-records": {
    permissions: ["STUDENT_RECORDS_CONVERSION_MANAGE", "STUDENT_RECORDS_REGISTRATION_MANAGE"],
  },
  "/operations/admission-correction-reviews": {
    permissions: [
      "STUDENT_RECORDS_ADMISSION_CORRECTION_CONFIRM",
      "FINANCE_ADMISSION_CORRECTION_CONFIRM",
    ],
  },
  "/operations/student-conversions": { permissions: ["STUDENT_RECORDS_CONVERSION_MANAGE"] },
  "/operations/students": { permissions: ["STUDENT_RECORDS_PROFILE_READ"] },
  "/operations/student-registrations": {
    permissions: [
      "STUDENT_RECORDS_REGISTRATION_MANAGE",
      "STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW",
      "STUDENT_RECORDS_AMENDMENT_REQUEST",
    ],
  },
  "/operations/registration-governance": {
    permissions: [
      "STUDENT_RECORDS_REGISTRATION_WINDOW_MANAGE",
      "STUDENT_RECORDS_REGISTRATION_WINDOW_APPROVE",
      "STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST",
      "STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE",
    ],
  },
  "/operations/registration-changes": {
    permissions: [
      "STUDENT_RECORDS_AMENDMENT_REQUEST",
      "STUDENT_RECORDS_AMENDMENT_APPROVE",
      "STUDENT_RECORDS_TRANSFER_DEPARTMENT_DECIDE",
      "STUDENT_RECORDS_TRANSFER_FACULTY_DECIDE",
      "STUDENT_RECORDS_TRANSFER_CREDIT_EVALUATE",
      "STUDENT_RECORDS_TRANSFER_EXECUTE",
    ],
  },
  "/operations/registration-reports": { permissions: ["STUDENT_RECORDS_REPORT_READ"] },
  // Academic Setup: catalogue reads are public, so each page needs its manage permissions.
  "/operations/dashboard/academic-setup": {
    permissionPrefixes: ["ACADEMIC_SETUP_", "ACADEMIC_REGISTRATION_RULE_"],
  },
  "/operations/catalogue-imports": { permissions: catalogueImportPermissions },
  "/operations/academic-structure": {
    permissionPrefixes: ["ACADEMIC_SETUP_UNIT_"],
    permissions: [
      "ACADEMIC_SETUP_MODULE_CREATE",
      "ACADEMIC_SETUP_PROGRAMME_CREATE",
      "ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE",
      "ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE",
    ],
  },
  "/operations/academic-calendar": {
    permissionPrefixes: [
      "ACADEMIC_SETUP_YEAR_",
      "ACADEMIC_SETUP_PERIOD_",
      "ACADEMIC_SETUP_INTAKE_",
    ],
  },
  "/operations/programmes": { permissionPrefixes: ["ACADEMIC_SETUP_PROGRAMME_"] },
  "/operations/modules": { permissionPrefixes: ["ACADEMIC_SETUP_MODULE_"] },
  "/operations/curriculum": {
    permissionPrefixes: ["ACADEMIC_SETUP_CURRICULUM_MODULE_", "ACADEMIC_SETUP_PROGRAMME_VERSION_"],
  },
  "/operations/academic-registration-rules": {
    permissionPrefixes: ["ACADEMIC_REGISTRATION_RULE_"],
  },
  // Teaching and Assessment
  "/operations/dashboard/assessment-results": {
    permissions: [
      "ASSESSMENT_RESULTS_OFFERING_READ",
      "ASSESSMENT_RESULTS_AMENDMENT_READ",
      "ASSESSMENT_RESULTS_BATCH_READ",
      "ASSESSMENT_RESULTS_DECISION_READ",
    ],
  },
  "/operations/assessment-schemes": { permissions: ["ASSESSMENT_RESULTS_OFFERING_READ"] },
  "/operations/assessment-capture": { permissions: ["ASSESSMENT_RESULTS_COMPONENT_ROSTER_READ"] },
  "/operations/assessment-amendments": { permissions: ["ASSESSMENT_RESULTS_AMENDMENT_READ"] },
  "/operations/grading-schemes": { permissions: ["ASSESSMENT_RESULTS_GRADING_READ"] },
  "/operations/result-batches": { permissions: ["ASSESSMENT_RESULTS_BATCH_READ"] },
  "/operations/result-corrections": { permissions: ["ASSESSMENT_RESULTS_PUBLISHED_RESULT_READ"] },
  "/operations/progression-rules": { permissions: ["ASSESSMENT_RESULTS_RULE_SET_READ"] },
  "/operations/progression-decisions": { permissions: ["ASSESSMENT_RESULTS_DECISION_READ"] },
  // Exams and Timetabling
  "/operations/dashboard/exams-timetabling": {
    permissions: ["EXAMS_SETUP_READ", "EXAMS_RUN_READ", "EXAMS_INVIGILATION_READ"],
  },
  "/operations/exam-setup": { permissions: ["EXAMS_SETUP_READ"] },
  "/operations/exam-timetables": { permissions: ["EXAMS_RUN_READ"] },
  "/operations/exam-invigilation": { permissions: ["EXAMS_INVIGILATION_READ"] },
  // Accommodation
  "/operations/dashboard/accommodation": {
    permissions: ["ACCOMMODATION_SETUP_READ", "ACCOMMODATION_OPERATION_READ"],
  },
  "/operations/accommodation": { permissions: ["ACCOMMODATION_SETUP_READ"] },
  "/operations/accommodation-operations": { permissions: ["ACCOMMODATION_OPERATION_READ"] },
  // Dining
  "/operations/dashboard/dining": { permissions: ["DINING_SETUP_READ", "DINING_OPERATION_READ"] },
  "/operations/dining": { permissions: ["DINING_SETUP_READ"] },
  "/operations/dining-operations": { permissions: ["DINING_OPERATION_READ"] },
  // Documents and Reporting
  "/operations/dashboard/documents": { permissions: ["DOCUMENTS_OFFICIAL_READ"] },
  "/operations/documents": { permissions: ["DOCUMENTS_OFFICIAL_READ"] },
  // Communications
  "/operations/communications": { permissions: ["COMMUNICATIONS_READ"] },
  // Notifications
  "/operations/notification-defaults": { permissions: ["NOTIFICATIONS_DEFAULTS_MANAGE"] },
  "/operations/dashboard/notifications": { permissions: ["NOTIFICATIONS_NOTIFICATION_READ"] },
  "/operations/notifications": { permissions: ["NOTIFICATIONS_NOTIFICATION_READ"] },
};

/** Sidebar group label for each Operations dashboard module. */
const groupLabelByDashboardModule: Record<string, string> = {
  core: "Core and Identity",
  "academic-setup": "Academic Setup",
  admissions: "Admissions",
  finance: "Finance",
  "student-records": "Student Records and Registration",
  "assessment-results": "Teaching and Assessment",
  "exams-timetabling": "Exams and Timetabling",
  accommodation: "Accommodation",
  dining: "Dining",
  documents: "Documents and Reporting",
  notifications: "Notifications",
};

/** The rule of a sidebar page, also covering its sub-pages such as a case detail page. */
function pageAccessRule(path: string): PageAccessRule | undefined {
  const normalizedPath = (path.split(/[?#]/)[0] ?? "").replace(/\/+$/, "");
  let matchedPath = "";
  for (const rulePath of Object.keys(pageAccessByNavigationPath)) {
    if (
      (normalizedPath === rulePath || normalizedPath.startsWith(`${rulePath}/`)) &&
      rulePath.length > matchedPath.length
    ) {
      matchedPath = rulePath;
    }
  }
  return matchedPath ? pageAccessByNavigationPath[matchedPath] : undefined;
}

/** Sidebar paths that carry a page rule; used by tests to keep every sidebar page covered. */
export const ruledNavigationPaths = Object.keys(pageAccessByNavigationPath);

export function useOperationsAccess() {
  const auth = useEmhareAuth();

  function canAccessNavigationGroup(groupLabel?: string) {
    if (!groupLabel || groupLabel === "Operations" || auth.isSystemAdministrator.value) {
      return true;
    }
    if (groupLabel === "Core and Identity") {
      return (
        coreIdentityPermissions.some(auth.hasPermission) ||
        authorizationPermissions.some(auth.hasPermission)
      );
    }
    return (navigationPermissionPrefixesByGroupLabel[groupLabel] ?? []).some(
      auth.hasPermissionPrefix,
    );
  }

  function canAccessNavigationItem(path?: string) {
    if (!path || auth.isSystemAdministrator.value) {
      return true;
    }
    const rule = pageAccessRule(path);
    if (!rule) {
      return true;
    }
    return Boolean(
      rule.permissions?.some(auth.hasPermission) ||
      rule.permissionPrefixes?.some(auth.hasPermissionPrefix),
    );
  }

  /** The group's items the user may open; an empty list means the whole group is hidden. */
  function visibleItems<Item extends { to?: string }>(
    groupLabel: string | undefined,
    items: Item[],
  ) {
    return canAccessNavigationGroup(groupLabel)
      ? items.filter((item) => canAccessNavigationItem(item.to))
      : [];
  }

  function canAccessDashboardModule(moduleKey: string, dashboardPath?: string) {
    const groupLabel = groupLabelByDashboardModule[moduleKey];
    return (
      Boolean(groupLabel) &&
      canAccessNavigationGroup(groupLabel) &&
      canAccessNavigationItem(dashboardPath)
    );
  }

  return {
    canAccessNavigationGroup,
    canAccessNavigationItem,
    visibleItems,
    canAccessDashboardModule,
  };
}
