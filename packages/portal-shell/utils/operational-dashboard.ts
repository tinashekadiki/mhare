// Author: Tinashe K

interface AcademicDashboardCounts {
  activeUnits: number;
  activeProgrammes: number;
  activeModules: number;
  openIntakes: number;
  openPeriods: number;
  draftCalendarRecords: number;
  inactiveCatalogueRecords: number;
  programmeStatusCounts: Record<string, number>;
  unitCounts: { label: string; value: number }[];
}
import type { AdmissionsPipelineReport } from "../types/admissions";

export type OperationalDashboardKey =
  | "core"
  | "academic-setup"
  | "admissions"
  | "finance"
  | "student-records"
  | "assessment-results"
  | "exams-timetabling"
  | "accommodation"
  | "dining"
  | "documents"
  | "notifications";

export type OperationalDashboardTone =
  "neutral" | "primary" | "success" | "warning" | "info" | "error";

export type OperationalDashboardModule = {
  key: OperationalDashboardKey;
  label: string;
  shortLabel: string;
  description: string;
  icon: string;
  dashboardPath: string;
  workspacePath: string;
};

export type OperationalDashboardMetric = {
  label: string;
  value: number;
  hint: string;
  icon: string;
  tone: OperationalDashboardTone;
};

export type OperationalDashboardAction = {
  label: string;
  value: number;
  description: string;
  to: string;
  icon: string;
  tone: OperationalDashboardTone;
};

export type OperationalDashboardDistribution = {
  label: string;
  value: number;
};

export type OperationalDashboardLink = {
  label: string;
  description: string;
  to: string;
  icon: string;
};

export type OperationalDashboardSnapshot = OperationalDashboardModule & {
  available: boolean;
  generatedAt: string;
  scopeNote: string;
  metrics: OperationalDashboardMetric[];
  summaryMetrics?: OperationalDashboardDistribution[];
  trend?: OperationalDashboardDistribution[];
  actions: OperationalDashboardAction[];
  distribution: OperationalDashboardDistribution[];
  links: OperationalDashboardLink[];
  errorMessage?: string;
  /** True when the signed-in user is not allowed to read this module (HTTP 403). */
  forbidden?: boolean;
};

export type OperationalDashboardApi = {
  request(path: string): Promise<unknown>;
};

export type OperationalDashboardScope = {
  academicPeriodId?: string | null;
};

type CoreStatistics = {
  userCount: number;
  roleCount: number;
  permissionCount: number;
  lookupSetCount: number;
};

type CoreOperationalReport = {
  generatedAt: string;
  inventory: CoreStatistics;
  loginSessionsLast24Hours: number;
  auditEventsLast24Hours: number;
};

const workflowStatuses = ["OPEN", "CLAIMED", "COMPLETED", "CANCELLED"] as const;
type WorkflowCounts = Partial<Record<(typeof workflowStatuses)[number], number>>;

export const operationalDashboardModules: OperationalDashboardModule[] = [
  moduleDefinition(
    "core",
    "Core and Identity",
    "Core",
    "Identity, access, reference data and workflow control.",
    "i-lucide-shield-check",
    "/operations/dashboard/core",
    "/operations/core",
  ),
  moduleDefinition(
    "academic-setup",
    "Academic Setup",
    "Academic",
    "Academic structures, calendars, programmes, Modules and curriculum readiness.",
    "i-lucide-school",
    "/operations/dashboard/academic-setup",
    "/operations/academic-structure",
  ),
  moduleDefinition(
    "admissions",
    "Admissions",
    "Admissions",
    "Applicant demand, payment clearance and rolling admissions workload.",
    "i-lucide-file-check-2",
    "/operations/admissions-dashboard",
    "/operations/admissions",
  ),
  moduleDefinition(
    "finance",
    "Finance",
    "Finance",
    "Pricing, billing, cash reconciliation and student-account evidence.",
    "i-lucide-receipt-text",
    "/operations/dashboard/finance",
    "/operations/finance-fees",
  ),
  moduleDefinition(
    "student-records",
    "Student Records and Registration",
    "Student Records",
    "Accepted-offer conversion and governed Module registration.",
    "i-lucide-user-round-check",
    "/operations/dashboard/student-records",
    "/operations/student-conversions",
  ),
  moduleDefinition(
    "assessment-results",
    "Teaching, Assessment and Results",
    "Assessment",
    "Assessment setup, mark amendments, result release and progression.",
    "i-lucide-clipboard-pen-line",
    "/operations/dashboard/assessment-results",
    "/operations/assessment-schemes",
  ),
  moduleDefinition(
    "exams-timetabling",
    "Exams and Timetabling",
    "Exams",
    "Exam readiness, timetable governance and room operations.",
    "i-lucide-calendar-clock",
    "/operations/dashboard/exams-timetabling",
    "/operations/exam-setup",
  ),
  moduleDefinition(
    "accommodation",
    "Accommodation",
    "Accommodation",
    "Inventory, applications, allocations, occupancy and billing handoff.",
    "i-lucide-building-2",
    "/operations/dashboard/accommodation",
    "/operations/accommodation",
  ),
  moduleDefinition(
    "dining",
    "Dining",
    "Dining",
    "Dining plans, student assignments, service sessions and meal access.",
    "i-lucide-utensils",
    "/operations/dashboard/dining",
    "/operations/dining",
  ),
  moduleDefinition(
    "documents",
    "Documents and Reporting",
    "Documents",
    "Uploaded evidence verification and stored official records.",
    "i-lucide-files",
    "/operations/dashboard/documents",
    "/operations/documents",
  ),
  moduleDefinition(
    "notifications",
    "Notifications",
    "Notifications",
    "Templates, delivery queues, provider evidence and retry workload.",
    "i-lucide-send",
    "/operations/dashboard/notifications",
    "/operations/notifications",
  ),
];

export function isOperationalDashboardKey(value: string): value is OperationalDashboardKey {
  return operationalDashboardModules.some((module) => module.key === value);
}

export async function loadOperationalDashboard(
  api: OperationalDashboardApi,
  key: OperationalDashboardKey,
  scope: OperationalDashboardScope = {},
): Promise<OperationalDashboardSnapshot> {
  switch (key) {
    case "core":
      return loadCoreDashboard(api);
    case "academic-setup":
      return loadAcademicDashboard(api);
    case "admissions":
      return loadAdmissionsDashboard(api);
    case "finance":
      return loadFinanceDashboard(api);
    case "student-records":
      return loadStudentRecordsDashboard(api, scope);
    case "assessment-results":
      return loadAssessmentDashboard(api);
    case "exams-timetabling":
      return loadExamsDashboard(api);
    case "accommodation":
      return loadAccommodationDashboard(api);
    case "dining":
      return loadDiningDashboard(api);
    case "documents":
      return loadDocumentsDashboard(api);
    case "notifications":
      return loadNotificationsDashboard(api);
  }
}

export async function loadOperationsOverview(
  api: OperationalDashboardApi,
  keys: OperationalDashboardKey[] = operationalDashboardModules.map((module) => module.key),
  scope: OperationalDashboardScope = {},
): Promise<OperationalDashboardSnapshot[]> {
  const results = await Promise.allSettled(
    keys.map((key) => loadOperationalDashboard(api, key, scope)),
  );
  return results.map((result, index) => {
    if (result.status === "fulfilled") return result.value;
    const key = keys[index]!;
    const definition = getModule(key);
    return {
      ...definition,
      available: false,
      generatedAt: "",
      scopeNote:
        "No metrics are shown when this service cannot be reached or the current role cannot read it.",
      metrics: [],
      actions: [],
      distribution: [],
      links: workspaceLinks(definition),
      errorMessage: errorMessage(result.reason),
      forbidden: isForbidden(result.reason),
    };
  });
}

async function loadCoreDashboard(
  api: OperationalDashboardApi,
): Promise<OperationalDashboardSnapshot> {
  const [report, workflowCounts] = await Promise.all([
    request<CoreOperationalReport>(api, "/api/core/reports/overview"),
    request<WorkflowCounts>(api, "/api/core/workflows/tasks/counts"),
  ]);
  const module = getModule("core");
  return snapshot(
    module,
    report.generatedAt,
    "Inventory counts are current; activity measures cover the last 24 hours.",
    [
      metric(
        "Users",
        report.inventory.userCount,
        "Provisioned local user records",
        "i-lucide-users",
        "primary",
      ),
      metric(
        "Roles",
        report.inventory.roleCount,
        `${report.inventory.permissionCount} governed permissions`,
        "i-lucide-shield-check",
        "info",
      ),
      metric(
        "Login sessions",
        report.loginSessionsLast24Hours,
        "Recorded in the last 24 hours",
        "i-lucide-log-in",
        "success",
      ),
      metric(
        "Audit events",
        report.auditEventsLast24Hours,
        `${report.inventory.lookupSetCount} managed lookup sets`,
        "i-lucide-history",
        "neutral",
      ),
    ],
    [
      action(
        "Open workflow tasks",
        workflowCounts.OPEN ?? 0,
        "Unclaimed governed work awaiting an authorised operator.",
        "/operations/core?tab=workflow",
        "i-lucide-inbox",
        "warning",
      ),
      action(
        "Claimed workflow tasks",
        workflowCounts.CLAIMED ?? 0,
        "Work already owned but not yet completed.",
        "/operations/core?tab=workflow",
        "i-lucide-user-check",
        "info",
      ),
    ],
    workflowStatuses.map((status) => ({
      label: title(status),
      value: workflowCounts[status] ?? 0,
    })),
    [
      link(
        "Core identity workspace",
        "Manage the institution profile, identities, access, reference data and audit.",
        "/operations/core",
        "i-lucide-shield-check",
      ),
    ],
  );
}

async function loadAcademicDashboard(
  api: OperationalDashboardApi,
): Promise<OperationalDashboardSnapshot> {
  const overview = await request<AcademicDashboardCounts>(api, "/api/academic/overview");
  const module = getModule("academic-setup");
  const dashboard = snapshot(
    module,
    now(),
    "Counts describe active governed catalogue records and the current intake calendar.",
    [
      metric(
        "Academic units",
        overview.activeUnits,
        "Active nodes in the governed hierarchy",
        "i-lucide-network",
        "primary",
      ),
      metric(
        "Active Programmes",
        overview.activeProgrammes,
        "Programme catalogue records",
        "i-lucide-graduation-cap",
        "info",
      ),
      metric(
        "Active Modules",
        overview.activeModules,
        "Reusable Module catalogue records",
        "i-lucide-book-open",
        "success",
      ),
      metric(
        "Open intakes",
        overview.openIntakes,
        `${overview.openPeriods} open academic periods`,
        "i-lucide-calendar-check-2",
        "neutral",
      ),
    ],
    [
      action(
        "Draft calendar records",
        overview.draftCalendarRecords,
        "Years, periods or intakes still awaiting controlled opening.",
        "/operations/academic-calendar",
        "i-lucide-calendar-range",
        "warning",
      ),
      action(
        "Inactive catalogue records",
        overview.inactiveCatalogueRecords,
        "Programme and Module records not currently active.",
        "/operations/programmes",
        "i-lucide-archive",
        "neutral",
      ),
    ],
    Object.entries(overview.programmeStatusCounts).map(([status, value]) => ({
      label: title(status),
      value,
    })),
    [
      link(
        "Academic structure",
        "Maintain hierarchy levels and academic units.",
        "/operations/academic-structure",
        "i-lucide-network",
      ),
      link(
        "Academic calendar",
        "Manage years, periods and admissions intakes.",
        "/operations/academic-calendar",
        "i-lucide-calendar-range",
      ),
      link(
        "Programmes",
        "Maintain Programme catalogue and reference data.",
        "/operations/programmes",
        "i-lucide-graduation-cap",
      ),
      link(
        "Modules",
        "Maintain the reusable Module catalogue.",
        "/operations/modules",
        "i-lucide-book-open",
      ),
      link(
        "Curriculum",
        "Version Programme curriculum and Module placement.",
        "/operations/curriculum",
        "i-lucide-list-tree",
      ),
    ],
  );
  return {
    ...dashboard,
    summaryMetrics: overview.unitCounts,
  };
}

async function loadAdmissionsDashboard(
  api: OperationalDashboardApi,
): Promise<OperationalDashboardSnapshot> {
  const report = await request<AdmissionsPipelineReport>(
    api,
    "/api/admissions/reports/pipeline-summary",
  );
  const status = new Map(report.statusCounts.map((item) => [item.code, item.count]));
  const payments = new Map(report.paymentCounts.map((item) => [item.code, item.count]));
  const module = getModule("admissions");
  return snapshot(
    module,
    report.generatedAt,
    "Applicants are deduplicated; ranked choices remain preference rows.",
    [
      metric(
        "Applications",
        report.totalApplications,
        "Distinct application records",
        "i-lucide-files",
        "primary",
      ),
      metric(
        "Applicants",
        report.totalApplicants,
        "Distinct people across applications",
        "i-lucide-users",
        "info",
      ),
      metric(
        "Payment cleared",
        value(payments, "PAID") + value(payments, "WAIVED"),
        "Confirmed payment or authorised waiver",
        "i-lucide-badge-check",
        "success",
      ),
      metric(
        "Ranked choices",
        report.rankedChoiceCounts.reduce((total, item) => total + item.choices, 0),
        "Choice rows, not applicant totals",
        "i-lucide-list-ordered",
        "neutral",
      ),
    ],
    [
      action(
        "Payment attention",
        value(payments, "PENDING"),
        "Fee-required applications without confirmed clearance.",
        "/operations/admissions?stage=VERIFICATION",
        "i-lucide-credit-card",
        "warning",
      ),
      action(
        "Verification",
        values(status, "SUBMITTED", "PAYMENT_PENDING", "INCOMPLETE"),
        "Submitted cases still completing Admissions clearance.",
        "/operations/admissions?stage=VERIFICATION",
        "i-lucide-shield-check",
        "primary",
      ),
      action(
        "Academic review",
        value(status, "UNDER_ACADEMIC_REVIEW"),
        "Verified applications awaiting academic recommendation or decision.",
        "/operations/admissions?stage=ACADEMIC_REVIEW",
        "i-lucide-building-2",
        "warning",
      ),
      action(
        "Accepted for conversion",
        value(status, "ACCEPTED"),
        "Accepted offers ready for Student Records handoff.",
        "/operations/student-conversions",
        "i-lucide-user-round-plus",
        "success",
      ),
    ],
    report.statusCounts.map((item) => ({ label: title(item.code), value: item.count })),
    [
      link(
        "Admissions overview",
        "Use filters, demand evidence and the complete workflow workload.",
        "/operations/admissions-dashboard",
        "i-lucide-layout-dashboard",
      ),
      link(
        "Admissions workflow",
        "Open the consolidated rolling Admissions queue.",
        "/operations/admissions",
        "i-lucide-workflow",
      ),
      link(
        "Admissions reports",
        "Open governed analysis and export workspaces.",
        "/operations/admissions-reports",
        "i-lucide-chart-no-axes-combined",
      ),
    ],
  );
}

async function loadFinanceDashboard(
  api: OperationalDashboardApi,
): Promise<OperationalDashboardSnapshot> {
  const [fees, billing, collections, accounts] = await Promise.all([
    request<{ activeDefinitions: number; pricingAttention: number }>(
      api,
      "/api/finance/fee-catalogues/counts",
    ),
    request<{ postedInvoices: number; pendingApproval: number }>(
      api,
      "/api/finance/billing/counts",
    ),
    request<{
      pending: number;
      reconciled: number;
      rejected: number;
      unratedPayments: number;
      draftCreditNotes: number;
    }>(api, "/api/finance/collections/counts"),
    request<number>(api, "/api/finance/collections/accounts/count"),
  ]);
  const module = getModule("finance");
  return snapshot(
    module,
    now(),
    "All monetary evidence is reported in its governed state; unrated transactions are never treated as USD-rated.",
    [
      metric(
        "Active fee definitions",
        fees.activeDefinitions,
        "Governed catalogue entries available to pricing",
        "i-lucide-badge-dollar-sign",
        "primary",
      ),
      metric(
        "Posted invoices",
        billing.postedInvoices,
        "Immutable receivable documents",
        "i-lucide-receipt-text",
        "info",
      ),
      metric(
        "Student accounts",
        accounts,
        "Permanent student-number accounts",
        "i-lucide-notebook-tabs",
        "success",
      ),
      metric(
        "Reconciled payments",
        collections.reconciled,
        "Non-reversed cash with reconciliation evidence",
        "i-lucide-landmark",
        "neutral",
      ),
    ],
    [
      action(
        "Pricing attention",
        fees.pricingAttention,
        "Draft or unrated effective prices awaiting Finance action.",
        "/operations/finance-fees",
        "i-lucide-badge-dollar-sign",
        "warning",
      ),
      action(
        "Billing approval",
        billing.pendingApproval,
        "Authoritative charge events awaiting independent approval.",
        "/operations/finance-billing",
        "i-lucide-stamp",
        "warning",
      ),
      action(
        "Cash reconciliation",
        collections.pending,
        "Captured payments awaiting reconciliation.",
        "/operations/finance-collections",
        "i-lucide-landmark",
        "info",
      ),
      action(
        "Unrated payments",
        collections.unratedPayments,
        "Transactions held until an effective exchange rate exists.",
        "/operations/finance-collections",
        "i-lucide-circle-dollar-sign",
        "error",
      ),
      action(
        "Draft credit notes",
        collections.draftCreditNotes,
        "Prepared corrections awaiting independent posting.",
        "/operations/finance-corrections",
        "i-lucide-git-compare-arrows",
        "neutral",
      ),
    ],
    [
      { label: "Pending", value: collections.pending },
      { label: "Reconciled", value: collections.reconciled },
      { label: "Rejected", value: collections.rejected },
    ].filter((item) => item.value > 0),
    financeLinks(),
  );
}

async function loadStudentRecordsDashboard(
  api: OperationalDashboardApi,
  scope: OperationalDashboardScope,
): Promise<OperationalDashboardSnapshot> {
  const { registrations, conversions, confirmedModules, months } = await request<{
    registrations: Record<string, number>;
    conversions: Record<string, number>;
    confirmedModules: number;
    months: { month: number; value: number }[];
  }>(
    api,
    "/api/student-records/reports/overview" +
      (scope.academicPeriodId
        ? "?academicPeriodId=" + encodeURIComponent(scope.academicPeriodId)
        : ""),
  );
  const module = getModule("student-records");
  const dashboard = snapshot(
    module,
    now(),
    scope.academicPeriodId
      ? "Registration metrics follow the selected academic period; conversion and registration totals remain separate."
      : "Conversion and registration are separate governed lifecycles; totals are not merged.",
    [
      metric(
        "Converted students",
        conversions.COMPLETED ?? 0,
        "Completed accepted-offer conversions",
        "i-lucide-user-round-check",
        "success",
      ),
      metric(
        "Registration records",
        Object.values(registrations).reduce((a, b) => a + b, 0),
        "Distinct student-period registration records",
        "i-lucide-clipboard-list",
        "primary",
      ),
      metric(
        "Confirmed registrations",
        registrations.CONFIRMED ?? 0,
        "Confirmed downstream roster evidence",
        "i-lucide-badge-check",
        "info",
      ),
      metric(
        "Registered Modules",
        confirmedModules,
        "Module rows on confirmed registrations",
        "i-lucide-book-open-check",
        "neutral",
      ),
    ],
    [
      action(
        "Failed conversions",
        conversions.FAILED ?? 0,
        "Provisioning failures requiring controlled retry.",
        "/operations/student-conversions",
        "i-lucide-triangle-alert",
        "error",
      ),
      action(
        "Conversions in progress",
        conversions.PROVISIONING ?? 0,
        "Cross-service provisioning still underway.",
        "/operations/student-conversions",
        "i-lucide-loader-circle",
        "info",
      ),
      action(
        "Registration drafts",
        registrations.DRAFT ?? 0,
        "Draft registrations awaiting student or Registry-assisted completion.",
        "/operations/student-registrations",
        "i-lucide-user-check",
        "warning",
      ),
      action(
        "Legacy registrations pending",
        (registrations.SUBMITTED ?? 0) + (registrations.ACADEMIC_APPROVED ?? 0),
        "Historical pending registrations that can use automatic completion.",
        "/operations/student-registrations",
        "i-lucide-stamp",
        "primary",
      ),
    ],
    Object.entries(registrations).map(([status, value]) => ({ label: title(status), value })),
    [
      link(
        "Student conversions",
        "Complete accepted-offer provisioning and recover failures.",
        "/operations/student-conversions",
        "i-lucide-user-round-check",
      ),
      link(
        "Student registration",
        "Build and govern curriculum-backed Module registrations.",
        "/operations/student-registrations",
        "i-lucide-clipboard-list",
      ),
    ],
  );
  return {
    ...dashboard,
    trend: months.map(({ month, value }) => ({
      label: new Intl.DateTimeFormat("en", { month: "short", timeZone: "UTC" }).format(
        new Date(Date.UTC(2000, month - 1)),
      ),
      value,
    })),
  };
}

async function loadAssessmentDashboard(
  api: OperationalDashboardApi,
): Promise<OperationalDashboardSnapshot> {
  const counts = await request<{
    activeOfferings: number;
    approvedSchemes: number;
    publishedResults: number;
    publishedProgression: number;
    requestedAmendments: number;
    pendingProgression: number;
    batchStatuses: Record<string, number>;
  }>(api, "/api/assessment-results/reports/overview");
  const module = getModule("assessment-results");
  return snapshot(
    module,
    now(),
    "Published result counts come only from governed published batches.",
    [
      metric(
        "Active offerings",
        counts.activeOfferings,
        "Module offerings open for controlled mark capture",
        "i-lucide-clipboard-pen-line",
        "primary",
      ),
      metric(
        "Approved schemes",
        counts.approvedSchemes,
        "Approved component and weighting versions",
        "i-lucide-list-checks",
        "info",
      ),
      metric(
        "Published results",
        counts.publishedResults,
        "Immutable result rows in published batches",
        "i-lucide-stamp",
        "success",
      ),
      metric(
        "Published progression",
        counts.publishedProgression,
        "Released student academic-standing decisions",
        "i-lucide-route",
        "neutral",
      ),
    ],
    [
      action(
        "Mark amendments",
        counts.requestedAmendments,
        "Submitted mark changes awaiting independent decision.",
        "/operations/assessment-amendments",
        "i-lucide-history",
        "warning",
      ),
      action(
        "Result moderation",
        counts.batchStatuses.SUBMITTED ?? 0,
        "Submitted result batches awaiting moderation.",
        "/operations/result-batches",
        "i-lucide-search-check",
        "warning",
      ),
      action(
        "Result approval",
        counts.batchStatuses.MODERATED ?? 0,
        "Moderated batches awaiting independent approval.",
        "/operations/result-batches",
        "i-lucide-badge-check",
        "primary",
      ),
      action(
        "Result publication",
        counts.batchStatuses.APPROVED ?? 0,
        "Approved batches awaiting controlled publication.",
        "/operations/result-batches",
        "i-lucide-send",
        "info",
      ),
      action(
        "Progression release",
        counts.pendingProgression,
        "Calculated decisions not yet published to students.",
        "/operations/progression-decisions",
        "i-lucide-route",
        "neutral",
      ),
    ],
    Object.entries(counts.batchStatuses).map(([status, value]) => ({
      label: title(status),
      value,
    })),
    assessmentLinks(),
  );
}

async function loadExamsDashboard(
  api: OperationalDashboardApi,
): Promise<OperationalDashboardSnapshot> {
  const [setup, runs, invigilation] = await Promise.all([
    request<{ activeVenues: number; approvedSessions: number; draftRecords: number }>(
      api,
      "/api/exams/setup/counts",
    ),
    request<Record<string, number>>(api, "/api/timetabling/runs/summary"),
    request<{ venueOperations: number; openSessions: number; unresolvedIncidents: number }>(
      api,
      "/api/exams/invigilation/counts",
    ),
  ]);
  const module = getModule("exams-timetabling");
  return snapshot(
    module,
    now(),
    "Timetable metrics describe governed generation runs; room operations come from published venue allocations.",
    [
      metric(
        "Approved sessions",
        setup.approvedSessions,
        "Exam sessions ready for timetable governance",
        "i-lucide-calendar-check-2",
        "primary",
      ),
      metric(
        "Active venues",
        setup.activeVenues,
        "Configured examination venues",
        "i-lucide-building-2",
        "info",
      ),
      metric(
        "Published timetables",
        runs.PUBLISHED ?? 0,
        "Immutable candidate timetable runs",
        "i-lucide-calendar-clock",
        "success",
      ),
      metric(
        "Room operations",
        invigilation.venueOperations,
        "Published venue and Module allocations",
        "i-lucide-clipboard-check",
        "neutral",
      ),
    ],
    [
      action(
        "Draft exam setup",
        setup.draftRecords,
        "Draft sessions and Module requirements awaiting approval.",
        "/operations/exam-setup",
        "i-lucide-file-pen-line",
        "warning",
      ),
      action(
        "Timetable review",
        (runs.GENERATED ?? 0) + (runs.REVIEWED ?? 0) + (runs.APPROVED ?? 0),
        "Generated runs not yet published.",
        "/operations/exam-timetables",
        "i-lucide-calendar-search",
        "warning",
      ),
      action(
        "Open attendance registers",
        invigilation.openSessions,
        "Venue registers still recording candidate attendance.",
        "/operations/exam-invigilation",
        "i-lucide-clipboard-list",
        "info",
      ),
      action(
        "Unresolved incidents",
        invigilation.unresolvedIncidents,
        "Reported examination incidents awaiting resolution.",
        "/operations/exam-invigilation",
        "i-lucide-triangle-alert",
        "error",
      ),
    ],
    Object.entries(runs).map(([status, value]) => ({ label: title(status), value })),
    [
      link(
        "Exam setup",
        "Govern sessions, venues, availability and Module requirements.",
        "/operations/exam-setup",
        "i-lucide-building-2",
      ),
      link(
        "Exam timetables",
        "Generate, review, approve and publish candidate timetables.",
        "/operations/exam-timetables",
        "i-lucide-calendar-clock",
      ),
      link(
        "Invigilation",
        "Operate attendance registers and examination incidents.",
        "/operations/exam-invigilation",
        "i-lucide-clipboard-check",
      ),
    ],
  );
}

async function loadAccommodationDashboard(
  api: OperationalDashboardApi,
): Promise<OperationalDashboardSnapshot> {
  const [setup, operations] = await Promise.all([
    request<{ availableRooms: number; usableBeds: number }>(api, "/api/accommodation/setup/counts"),
    request<{
      applications: number;
      pendingApplications: number;
      ratesNeedingAttention: number;
      activeWaitlist: number;
      billingFailures: number;
      allocations: Record<string, number>;
    }>(api, "/api/accommodation/operations/counts"),
  ]);
  const { allocations } = operations;
  const checkedIn = allocations.CHECKED_IN ?? 0;
  const module = getModule("accommodation");
  return snapshot(
    module,
    now(),
    "Capacity uses active rooms in available condition; allocations remain separate from application totals.",
    [
      metric(
        "Available rooms",
        setup.availableRooms,
        "Active rooms not in maintenance or out of service",
        "i-lucide-bed-single",
        "primary",
      ),
      metric(
        "Usable beds",
        setup.usableBeds,
        "Capacity across available rooms",
        "i-lucide-bed-double",
        "info",
      ),
      metric(
        "Applications",
        operations.applications,
        "Accommodation application records",
        "i-lucide-clipboard-list",
        "neutral",
      ),
      metric(
        "Current allocations",
        (allocations.ALLOCATED ?? 0) + checkedIn,
        `${checkedIn} checked in`,
        "i-lucide-key-round",
        "success",
      ),
    ],
    [
      action(
        "Rate attention",
        operations.ratesNeedingAttention,
        "Draft or unrated accommodation prices awaiting governance.",
        "/operations/accommodation-operations",
        "i-lucide-badge-dollar-sign",
        "warning",
      ),
      action(
        "Application processing",
        operations.pendingApplications,
        "Applications awaiting eligibility or allocation action.",
        "/operations/accommodation-operations",
        "i-lucide-clipboard-check",
        "warning",
      ),
      action(
        "Active waitlist",
        operations.activeWaitlist,
        "Prioritised students still awaiting a room.",
        "/operations/accommodation-operations",
        "i-lucide-list-ordered",
        "info",
      ),
      action(
        "Proposed allocations",
        allocations.PROPOSED ?? 0,
        "Room allocations awaiting controlled approval.",
        "/operations/accommodation-operations",
        "i-lucide-key-round",
        "primary",
      ),
      action(
        "Billing failures",
        operations.billingFailures,
        "Allocation billing handoffs requiring recovery.",
        "/operations/accommodation-operations",
        "i-lucide-triangle-alert",
        "error",
      ),
    ],
    Object.entries(allocations).map(([status, value]) => ({ label: title(status), value })),
    [
      link(
        "Inventory and periods",
        "Manage premises, halls, rooms and application periods.",
        "/operations/accommodation",
        "i-lucide-bed-single",
      ),
      link(
        "Applications and occupancy",
        "Process rates, applications, waitlists and room allocations.",
        "/operations/accommodation-operations",
        "i-lucide-clipboard-check",
      ),
    ],
  );
}

async function loadDiningDashboard(
  api: OperationalDashboardApi,
): Promise<OperationalDashboardSnapshot> {
  const [setup, operations] = await Promise.all([
    request<{ activeHalls: number; activePlans: number; draftPlans: number }>(
      api,
      "/api/dining/setup/counts",
    ),
    request<{
      activeAssignments: number;
      admitted: number;
      denied: number;
      criticalDietaryNeeds: number;
      sessions: Record<string, number>;
    }>(api, "/api/dining/operations/counts"),
  ]);
  const module = getModule("dining");
  return snapshot(
    module,
    now(),
    "Meal attendance is counted from event evidence; reversed events are excluded from net admitted meals.",
    [
      metric(
        "Active dining halls",
        setup.activeHalls,
        "Halls available for service routing",
        "i-lucide-utensils",
        "primary",
      ),
      metric(
        "Active plans",
        setup.activePlans,
        "Governed student meal entitlements",
        "i-lucide-notebook-tabs",
        "info",
      ),
      metric(
        "Active assignments",
        operations.activeAssignments,
        "Students with current dining access",
        "i-lucide-users",
        "success",
      ),
      metric(
        "Net meals admitted",
        operations.admitted,
        "Admitted attendance events excluding reversals",
        "i-lucide-scan-line",
        "neutral",
      ),
    ],
    [
      action(
        "Draft dining plans",
        setup.draftPlans,
        "Plans awaiting entitlement completion and activation.",
        "/operations/dining",
        "i-lucide-file-pen-line",
        "warning",
      ),
      action(
        "Planned sessions",
        operations.sessions.PLANNED ?? 0,
        "Meal service sessions awaiting opening.",
        "/operations/dining-operations",
        "i-lucide-calendar-clock",
        "neutral",
      ),
      action(
        "Open sessions",
        operations.sessions.OPEN ?? 0,
        "Meal services currently accepting attendance.",
        "/operations/dining-operations",
        "i-lucide-door-open",
        "info",
      ),
      action(
        "Critical dietary needs",
        operations.criticalDietaryNeeds,
        "Active clinical restrictions requiring service attention.",
        "/operations/dining-operations",
        "i-lucide-heart-pulse",
        "error",
      ),
      action(
        "Denied meal access",
        operations.denied,
        "Non-reversed denials retained for operational review.",
        "/operations/dining-operations",
        "i-lucide-shield-x",
        "warning",
      ),
    ],
    Object.entries(operations.sessions).map(([status, value]) => ({ label: title(status), value })),
    [
      link(
        "Halls, plans and attendants",
        "Maintain dining setup and controlled entitlement plans.",
        "/operations/dining",
        "i-lucide-notebook-tabs",
      ),
      link(
        "Assignments and meal access",
        "Operate student access, dietary needs and service sessions.",
        "/operations/dining-operations",
        "i-lucide-scan-line",
      ),
    ],
  );
}

async function loadDocumentsDashboard(
  api: OperationalDashboardApi,
): Promise<OperationalDashboardSnapshot> {
  type Counts = { statuses: Record<string, number>; retryAvailable: number };
  const [uploads, officialDocuments] = await Promise.all([
    request<Counts>(api, "/api/documents/uploads/counts"),
    request<Counts>(api, "/api/documents/counts"),
  ]);
  const module = getModule("documents");
  return snapshot(
    module,
    now(),
    "Uploaded evidence and generated official records are separate governed collections.",
    [
      metric(
        "Uploaded evidence",
        Object.values(uploads.statuses).reduce((sum, value) => sum + value, 0),
        "Private evidence records in object storage",
        "i-lucide-upload",
        "primary",
      ),
      metric(
        "Verified uploads",
        uploads.statuses.VERIFIED ?? 0,
        "Evidence with a recorded verification decision",
        "i-lucide-badge-check",
        "success",
      ),
      metric(
        "Stored official records",
        officialDocuments.statuses.STORED ?? 0,
        "Generated documents ready for controlled download",
        "i-lucide-files",
        "info",
      ),
      metric(
        "Generation failures",
        officialDocuments.statuses.FAILED ?? 0,
        "Official outputs requiring retry or investigation",
        "i-lucide-file-warning",
        "error",
      ),
    ],
    [
      action(
        "Verification queue",
        uploads.statuses.PENDING ?? 0,
        "Uploaded evidence awaiting an authorised decision.",
        "/operations/documents?tab=uploaded",
        "i-lucide-shield-check",
        "warning",
      ),
      action(
        "Rejected evidence",
        uploads.statuses.REJECTED ?? 0,
        "Rejected uploads retained with decision evidence.",
        "/operations/documents?tab=uploaded",
        "i-lucide-file-x-2",
        "neutral",
      ),
      action(
        "Generation in progress",
        (officialDocuments.statuses.REQUESTED ?? 0) + (officialDocuments.statuses.GENERATING ?? 0),
        "Official documents not yet stored.",
        "/operations/documents?tab=official",
        "i-lucide-loader-circle",
        "info",
      ),
      action(
        "Retry official records",
        officialDocuments.retryAvailable,
        "Failed generations currently eligible for controlled retry.",
        "/operations/documents?tab=official",
        "i-lucide-refresh-cw",
        "error",
      ),
    ],
    Object.entries(officialDocuments.statuses).map(([status, value]) => ({
      label: title(status),
      value,
    })),
    [
      link(
        "Document register",
        "Verify uploaded evidence and operate generated official records.",
        "/operations/documents",
        "i-lucide-files",
      ),
    ],
  );
}

async function loadNotificationsDashboard(
  api: OperationalDashboardApi,
): Promise<OperationalDashboardSnapshot> {
  const register = await request<Record<string, number>>(api, "/api/notifications/summary");
  const module = getModule("notifications");
  return snapshot(
    module,
    now(),
    "Delivery state is operational evidence and never changes the originating business decision.",
    [
      metric(
        "Active templates",
        register.active ?? 0,
        "Governed templates available for delivery",
        "i-lucide-file-code-2",
        "primary",
      ),
      metric(
        "Sent requests",
        register.SENT ?? 0,
        "Requests accepted by the configured provider",
        "i-lucide-send",
        "success",
      ),
      metric(
        "Delivered callbacks",
        register.delivered ?? 0,
        "Provider-confirmed delivery evidence",
        "i-lucide-webhook",
        "info",
      ),
      metric(
        "Unread in-app",
        register.unread ?? 0,
        "Recipient-owned messages not yet read",
        "i-lucide-bell",
        "neutral",
      ),
    ],
    [
      action(
        "Delivery queue",
        (register.QUEUED ?? 0) + (register.PROCESSING ?? 0) + (register.RETRY_SCHEDULED ?? 0),
        "Requests still awaiting terminal provider outcome.",
        "/operations/notifications?dataset=requests",
        "i-lucide-send",
        "info",
      ),
      action(
        "Failed deliveries",
        register.FAILED ?? 0,
        "Delivery requests eligible for investigated retry.",
        "/operations/notifications?dataset=requests",
        "i-lucide-triangle-alert",
        "error",
      ),
      action(
        "Dead integration events",
        register.dead ?? 0,
        "Business intents requiring manual recovery.",
        "/operations/notifications?dataset=inbox",
        "i-lucide-inbox",
        "error",
      ),
      action(
        "Bounced messages",
        register.bounced ?? 0,
        "Provider-confirmed bounces requiring recipient review.",
        "/operations/notifications?dataset=callbacks",
        "i-lucide-mail-warning",
        "warning",
      ),
    ],
    Object.entries(register)
      .filter(([key]) => key === key.toUpperCase())
      .map(([key, value]) => ({ label: title(key), value })),
    [
      link(
        "Notification operations",
        "Operate templates, consent, delivery, retries and provider evidence.",
        "/operations/notifications",
        "i-lucide-send",
      ),
    ],
  );
}

function moduleDefinition(
  key: OperationalDashboardKey,
  label: string,
  shortLabel: string,
  description: string,
  icon: string,
  dashboardPath: string,
  workspacePath: string,
): OperationalDashboardModule {
  return { key, label, shortLabel, description, icon, dashboardPath, workspacePath };
}

function getModule(key: OperationalDashboardKey) {
  return operationalDashboardModules.find((module) => module.key === key)!;
}

function snapshot(
  module: OperationalDashboardModule,
  generatedAt: string,
  scopeNote: string,
  metrics: OperationalDashboardMetric[],
  actions: OperationalDashboardAction[],
  distribution: OperationalDashboardDistribution[],
  links: OperationalDashboardLink[],
): OperationalDashboardSnapshot {
  return {
    ...module,
    available: true,
    generatedAt,
    scopeNote,
    metrics,
    actions,
    distribution,
    links,
  };
}

function metric(
  label: string,
  value: number,
  hint: string,
  icon: string,
  tone: OperationalDashboardTone,
): OperationalDashboardMetric {
  return { label, value, hint, icon, tone };
}

function action(
  label: string,
  value: number,
  description: string,
  to: string,
  icon: string,
  tone: OperationalDashboardTone,
): OperationalDashboardAction {
  return { label, value, description, to, icon, tone: value > 0 ? tone : "neutral" };
}

function link(
  label: string,
  description: string,
  to: string,
  icon: string,
): OperationalDashboardLink {
  return { label, description, to, icon };
}

function workspaceLinks(module: OperationalDashboardModule) {
  return [link(`Open ${module.shortLabel}`, module.description, module.workspacePath, module.icon)];
}

function financeLinks(): OperationalDashboardLink[] {
  return [
    link(
      "Fee catalogue",
      "Govern fee definitions and effective pricing.",
      "/operations/finance-fees",
      "i-lucide-badge-dollar-sign",
    ),
    link(
      "Billing and invoices",
      "Approve charge events and post invoices.",
      "/operations/finance-billing",
      "i-lucide-receipt-text",
    ),
    link(
      "Cash collections",
      "Rate, reconcile, receipt and allocate cash.",
      "/operations/finance-collections",
      "i-lucide-landmark",
    ),
    link(
      "Finance corrections",
      "Post controlled credit notes and reversals.",
      "/operations/finance-corrections",
      "i-lucide-git-compare-arrows",
    ),
    link(
      "Student accounts",
      "Inspect chronological student-account evidence.",
      "/operations/finance-accounts",
      "i-lucide-notebook-tabs",
    ),
  ];
}

function assessmentLinks(): OperationalDashboardLink[] {
  return [
    link(
      "Assessment schemes",
      "Govern Module offerings and component rules.",
      "/operations/assessment-schemes",
      "i-lucide-list-checks",
    ),
    link(
      "Mark capture",
      "Capture and submit marks against confirmed rosters.",
      "/operations/assessment-capture",
      "i-lucide-clipboard-pen-line",
    ),
    link(
      "Mark amendments",
      "Decide controlled changes to submitted evidence.",
      "/operations/assessment-amendments",
      "i-lucide-history",
    ),
    link(
      "Result board",
      "Moderate, approve and publish result batches.",
      "/operations/result-batches",
      "i-lucide-stamp",
    ),
    link(
      "Result corrections",
      "Govern published result amendments.",
      "/operations/result-corrections",
      "i-lucide-git-compare-arrows",
    ),
    link(
      "Progression decisions",
      "Calculate and release academic standing.",
      "/operations/progression-decisions",
      "i-lucide-route",
    ),
  ];
}

async function request<T>(api: OperationalDashboardApi, path: string): Promise<T> {
  return api.request(path) as Promise<T>;
}

function distributionFrom<T>(items: T[], classifier: (item: T) => string) {
  return items
    .map(classifier)
    .reduce(distributionReducer, [] as OperationalDashboardDistribution[]);
}

function distributionReducer(distribution: OperationalDashboardDistribution[], status: string) {
  const label = title(status);
  const existing = distribution.find((item) => item.label === label);
  if (existing) existing.value += 1;
  else distribution.push({ label, value: 1 });
  return distribution;
}

function value(counts: Map<string, number>, key: string) {
  return counts.get(key) ?? 0;
}

function values(counts: Map<string, number>, ...keys: string[]) {
  return keys.reduce((total, key) => total + value(counts, key), 0);
}

function title(value: string) {
  return value
    .toLowerCase()
    .split("_")
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
    .join(" ");
}

function now() {
  return new Date().toISOString();
}

function isForbidden(error: unknown) {
  if (!error || typeof error !== "object") return false;
  const failure = error as { statusCode?: number; status?: number; response?: { status?: number } };
  return (failure.statusCode ?? failure.status ?? failure.response?.status) === 403;
}

function errorMessage(error: unknown) {
  if (error instanceof Error && error.message) return error.message;
  return "This module could not provide operational metrics.";
}
