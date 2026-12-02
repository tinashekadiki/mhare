// Author: Tinashe K
// Which operations modules the signed-in staff member may see. Shared by the sidebar and the
// Operations dashboard so both hide the same modules.

const coreIdentityPermissions = [
  "CORE_INSTITUTION_MANAGE",
  "CORE_USER_MANAGE",
  "CORE_ROLE_MANAGE",
  "CORE_PERMISSION_MANAGE",
  "CORE_ROLE_ASSIGN",
  "CORE_REFERENCE_MANAGE",
  "CORE_AUDIT_READ",
  "CORE_WORKFLOW_MANAGE",
  "CORE_WORKFLOW_TASK",
  "CORE_AUTHORIZATION_ROLE_MANAGE",
  "CORE_AUTHORIZATION_ASSIGN",
  "CORE_AUTHORIZATION_APPROVE",
  "CORE_AUTHORIZATION_SYNC",
  "ADMISSIONS_APPLICATION_REVIEW",
  "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
];
const navigationAccessByGroupLabel: Record<
  string,
  { roleCodes: string[]; permissionPrefixes: string[] }
> = {
  "Academic Setup": {
    roleCodes: ["ACADEMIC_ADMIN"],
    permissionPrefixes: ["ACADEMIC_SETUP_"],
  },
  Admissions: {
    roleCodes: ["ADMISSIONS_OFFICER"],
    permissionPrefixes: ["ADMISSIONS_"],
  },
  Finance: {
    roleCodes: ["FINANCE_OFFICER"],
    permissionPrefixes: ["FINANCE_"],
  },
  "Student Records and Registration": {
    roleCodes: ["REGISTRY_OFFICER"],
    permissionPrefixes: ["STUDENT_RECORDS_"],
  },
  "Teaching and Assessment": {
    roleCodes: ["ACADEMIC_ADMIN", "ASSESSMENT_OFFICER"],
    permissionPrefixes: ["ASSESSMENT_RESULTS_"],
  },
  "Exams and Timetabling": {
    roleCodes: ["EXAMS_OFFICER", "EXAM_INVIGILATOR"],
    permissionPrefixes: ["EXAMS_"],
  },
  Accommodation: {
    roleCodes: ["ACCOMMODATION_OFFICER"],
    permissionPrefixes: ["ACCOMMODATION_"],
  },
  Dining: {
    roleCodes: ["DINING_OFFICER"],
    permissionPrefixes: ["DINING_"],
  },
  "Documents and Reporting": {
    roleCodes: ["DOCUMENTS_OFFICER", "REPORTING_OFFICER"],
    permissionPrefixes: ["DOCUMENTS_"],
  },
  Notifications: {
    roleCodes: ["NOTIFICATIONS_OFFICER"],
    permissionPrefixes: ["NOTIFICATIONS_"],
  },
  Communications: {
    roleCodes: ["COMMUNICATIONS_AUTHOR", "COMMUNICATIONS_APPROVER"],
    permissionPrefixes: ["COMMUNICATIONS_"],
  },
};

/**
 * Pages that need more than access to their sidebar group. The user needs one of the listed roles
 * or permissions; these mirror the backend @PreAuthorize rules for each page's data.
 */
type PageAccessRule = { roleCodes?: string[]; permissions?: string[] };
const pageAccessByNavigationPath: Record<string, PageAccessRule> = {
  // GET /api/core/reports/overview
  "/operations/dashboard/core": { permissions: ["CORE_AUDIT_READ"] },
  // GET /api/core/authorization/**
  "/operations/authorization": {
    permissions: [
      "CORE_AUTHORIZATION_ROLE_MANAGE",
      "CORE_AUTHORIZATION_ASSIGN",
      "CORE_AUTHORIZATION_APPROVE",
      "CORE_AUTHORIZATION_SYNC",
    ],
  },
  // Admissions: setup pages need setup rights; case pages need review (or faculty recommendation).
  "/operations/admissions-dashboard": { permissions: ["ADMISSIONS_APPLICATION_REVIEW"] },
  "/operations/admissions": {
    permissions: ["ADMISSIONS_APPLICATION_REVIEW", "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND"],
  },
  "/operations/application-types": { permissions: ["ADMISSIONS_SETUP_MANAGE"] },
  "/operations/programme-requirements": { permissions: ["ADMISSIONS_SETUP_MANAGE"] },
  "/operations/applicants": { permissions: ["ADMISSIONS_APPLICATION_REVIEW"] },
  "/operations/admissions-reports": { permissions: ["ADMISSIONS_APPLICATION_REVIEW"] },
  // Finance pages need the permissions behind the data they load (ADR-0023). A system
  // administrator grants any of these to a role in "Roles and access".
  "/operations/dashboard/finance": {
    permissions: ["FINANCE_FEE_CATALOGUE_READ", "FINANCE_BILLING_READ", "FINANCE_COLLECTIONS_READ"],
  },
  "/operations/finance-fees": {
    permissions: [
      "FINANCE_FEE_STRUCTURE_READ",
      "FINANCE_FEE_CATALOGUE_READ",
      "FINANCE_STUDENT_DISCOUNT_READ",
    ],
  },
  "/operations/finance-billing": { permissions: ["FINANCE_BILLING_READ"] },
  "/operations/finance-collections": { permissions: ["FINANCE_COLLECTIONS_READ"] },
  "/operations/finance-corrections": { permissions: ["FINANCE_COLLECTIONS_READ"] },
  "/operations/finance-accounts": { permissions: ["FINANCE_STUDENT_ACCOUNT_READ"] },
  "/operations/finance-clearance-policies": { permissions: ["FINANCE_CLEARANCE_POLICY_READ"] },
  // Student Records pages: bundled roles from other areas hold only student profile reads, so
  // each page needs the permissions behind its own data.
  "/operations/dashboard/student-records": {
    permissions: ["STUDENT_RECORDS_CONVERSION_MANAGE", "STUDENT_RECORDS_REGISTRATION_MANAGE"],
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
    permissions: ["STUDENT_RECORDS_AMENDMENT_REQUEST", "STUDENT_RECORDS_AMENDMENT_APPROVE"],
  },
  "/operations/registration-reports": { permissions: ["STUDENT_RECORDS_REPORT_READ"] },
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

export function useOperationsAccess() {
  const auth = useEmhareAuth();

  function canAccessNavigationGroup(groupLabel?: string) {
    if (!groupLabel || groupLabel === "Operations" || auth.isSystemAdministrator.value) {
      return true;
    }
    if (groupLabel === "Core and Identity") {
      return coreIdentityPermissions.some(auth.hasPermission);
    }
    const accessRule = navigationAccessByGroupLabel[groupLabel];
    if (!accessRule) {
      return false;
    }
    return (
      accessRule.roleCodes.some(auth.hasRole) ||
      accessRule.permissionPrefixes.some(auth.hasPermissionPrefix)
    );
  }

  function canAccessNavigationItem(path?: string) {
    if (!path || auth.isSystemAdministrator.value) {
      return true;
    }
    const rule = pageAccessByNavigationPath[path];
    if (!rule) {
      return true;
    }
    return Boolean(
      rule.roleCodes?.some(auth.hasRole) || rule.permissions?.some(auth.hasPermission),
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
