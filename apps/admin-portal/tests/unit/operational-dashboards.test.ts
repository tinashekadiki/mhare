// Author: Tinashe K

import { describe, expect, it, vi } from "vitest";
import {
  isOperationalDashboardKey,
  loadOperationalDashboard,
  loadOperationsOverview,
  operationalDashboardModules,
} from "../../../../packages/portal-shell/utils/operational-dashboard";

describe("Operational dashboards", () => {
  it("catalogues every implemented operational domain with a dedicated dashboard destination", () => {
    expect(operationalDashboardModules.map((module) => module.key)).toEqual([
      "core",
      "academic-setup",
      "admissions",
      "finance",
      "student-records",
      "assessment-results",
      "exams-timetabling",
      "accommodation",
      "dining",
      "documents",
      "notifications",
    ]);
    expect(new Set(operationalDashboardModules.map((module) => module.dashboardPath)).size).toBe(
      11,
    );
    expect(
      operationalDashboardModules.find((module) => module.key === "admissions")?.dashboardPath,
    ).toBe("/operations/admissions-dashboard");
    expect(isOperationalDashboardKey("finance")).toBe(true);
    expect(isOperationalDashboardKey("unknown")).toBe(false);
  });

  it("derives Finance workload from governed pricing, billing and collection state", async () => {
    const request = vi.fn(async (path: string) => {
      if (path === "/api/finance/fee-catalogues/counts")
        return { activeDefinitions: 1, pricingAttention: 1 };
      if (path === "/api/finance/billing/counts") return { postedInvoices: 1, pendingApproval: 1 };
      if (path === "/api/finance/collections/counts")
        return { reconciled: 1, pending: 1, rejected: 0, unratedPayments: 1, draftCreditNotes: 1 };
      if (path === "/api/finance/collections/accounts/count") {
        return 2;
      }
      throw new Error(`Unexpected request: ${path}`);
    });

    const snapshot = await loadOperationalDashboard({ request }, "finance");

    expect(snapshot.metrics.map((metric) => [metric.label, metric.value])).toEqual([
      ["Active fee definitions", 1],
      ["Posted invoices", 1],
      ["Student accounts", 2],
      ["Reconciled payments", 1],
    ]);
    expect(snapshot.actions.map((action) => [action.label, action.value])).toEqual(
      expect.arrayContaining([
        ["Pricing attention", 1],
        ["Billing approval", 1],
        ["Cash reconciliation", 1],
        ["Unrated payments", 1],
        ["Draft credit notes", 1],
      ]),
    );
  });

  it("keeps the main dashboard available when one service cannot provide metrics", async () => {
    const request = vi.fn(async (path: string) => {
      if (path.startsWith("/api/core/")) throw new Error("Core is unavailable");
      if (path === "/api/academic/overview") {
        return {
          activeUnits: 1,
          activeProgrammes: 1,
          activeModules: 1,
          openIntakes: 1,
          openPeriods: 1,
          draftCalendarRecords: 3,
          inactiveCatalogueRecords: 2,
          programmeStatusCounts: { ACTIVE: 1, DRAFT: 1 },
          unitCounts: [
            { label: "Faculty", value: 2 },
            { label: "Department", value: 1 },
          ],
        };
      }
      throw new Error(`Unavailable in this focused test: ${path}`);
    });

    const overview = await loadOperationsOverview({ request }, ["core", "academic-setup"]);

    expect(overview).toHaveLength(2);
    expect(overview.find((module) => module.key === "core")).toMatchObject({ available: false });
    expect(overview.find((module) => module.key === "academic-setup")).toMatchObject({
      available: true,
    });
  });

  it("scopes Student Records registration metrics to the selected academic period", async () => {
    const request = vi.fn(async (path: string) => {
      if (path === "/api/student-records/reports/overview?academicPeriodId=period-current")
        return {
          conversions: {},
          registrations: { SUBMITTED: 1 },
          confirmedModules: 0,
          months: [{ month: 8, value: 1 }],
        };
      throw new Error(`Unexpected request: ${path}`);
    });

    const snapshot = await loadOperationalDashboard({ request }, "student-records", {
      academicPeriodId: "period-current",
    });

    expect(snapshot.metrics.find((metric) => metric.label === "Registration records")?.value).toBe(
      1,
    );
    expect(
      snapshot.actions.find((action) => action.label === "Legacy registrations pending")?.value,
    ).toBe(1);
    expect(snapshot.distribution).toEqual([{ label: "Submitted", value: 1 }]);
    expect(snapshot.trend).toEqual([{ label: "Aug", value: 1 }]);
  });

  it("groups active academic units by the configured unit-type vocabulary", async () => {
    const request = vi.fn(async () => ({
      activeUnits: 1,
      activeProgrammes: 1,
      activeModules: 1,
      openIntakes: 1,
      openPeriods: 1,
      draftCalendarRecords: 3,
      inactiveCatalogueRecords: 2,
      programmeStatusCounts: { ACTIVE: 1, DRAFT: 1 },
      unitCounts: [
        { label: "Faculty", value: 2 },
        { label: "Department", value: 1 },
      ],
    }));

    const snapshot = await loadOperationalDashboard({ request }, "academic-setup");

    expect(snapshot.summaryMetrics).toEqual([
      { label: "Faculty", value: 2 },
      { label: "Department", value: 1 },
    ]);
  });

  it("builds live snapshots for every implemented service contract", async () => {
    const responses: Record<string, unknown> = {
      "/api/core/reports/overview": {
        generatedAt: "2026-08-16T10:00:00Z",
        inventory: { userCount: 4, roleCount: 3, permissionCount: 8, lookupSetCount: 2 },
        loginSessionsLast24Hours: 2,
        auditEventsLast24Hours: 5,
      },
      "/api/core/workflows/tasks/counts": { OPEN: 1, CLAIMED: 1, COMPLETED: 1, CANCELLED: 1 },
      "/api/academic/overview": {
        activeUnits: 1,
        activeProgrammes: 1,
        activeModules: 1,
        openIntakes: 1,
        openPeriods: 1,
        draftCalendarRecords: 3,
        inactiveCatalogueRecords: 2,
        programmeStatusCounts: { ACTIVE: 1, DRAFT: 1 },
        unitCounts: [
          { label: "Faculty", value: 2 },
          { label: "Department", value: 1 },
        ],
      },
      "/api/admissions/reports/pipeline-summary": {
        generatedAt: "2026-08-16T10:00:00Z",
        totalApplications: 4,
        totalApplicants: 3,
        statusCounts: [
          { code: "SUBMITTED", count: 1 },
          { code: "UNDER_ACADEMIC_REVIEW", count: 1 },
          { code: "ACCEPTED", count: 1 },
        ],
        paymentCounts: [
          { code: "PAID", count: 1 },
          { code: "WAIVED", count: 1 },
          { code: "PENDING", count: 2 },
        ],
        categoryCounts: [],
        genderCounts: [],
        rankedChoiceCounts: [{ rank: 1, choices: 3 }],
        intakeStatistics: [],
        programmeStatistics: [],
        filterOptions: {
          intakes: [],
          applicationTypes: [],
          programmes: [],
          categories: [],
          genders: [],
        },
      },
      "/api/finance/fee-catalogues/counts": { activeDefinitions: 1, pricingAttention: 1 },
      "/api/finance/billing/counts": { postedInvoices: 1, pendingApproval: 1 },
      "/api/finance/collections/counts": {
        reconciled: 1,
        pending: 1,
        rejected: 1,
        unratedPayments: 1,
        draftCreditNotes: 1,
      },
      "/api/finance/collections/accounts/count": 1,
      "/api/student-records/reports/overview": {
        conversions: { COMPLETED: 1, PROVISIONING: 1, FAILED: 1 },
        registrations: { DRAFT: 1, SUBMITTED: 1, ACADEMIC_APPROVED: 1, CONFIRMED: 1 },
        confirmedModules: 2,
        months: [
          { month: 5, value: 1 },
          { month: 6, value: 2 },
          { month: 7, value: 1 },
        ],
      },
      "/api/assessment-results/reports/overview": {
        activeOfferings: 1,
        approvedSchemes: 1,
        publishedResults: 2,
        publishedProgression: 1,
        requestedAmendments: 1,
        pendingProgression: 3,
        batchStatuses: {
          DRAFT: 1,
          SUBMITTED: 1,
          MODERATED: 1,
          APPROVED: 1,
          PUBLISHED: 1,
          REJECTED: 1,
        },
      },
      "/api/exams/setup/counts": { activeVenues: 1, approvedSessions: 1, draftRecords: 2 },
      "/api/timetabling/runs/summary": {
        GENERATED: 1,
        REVIEWED: 1,
        APPROVED: 1,
        PUBLISHED: 1,
        REJECTED: 1,
      },
      "/api/exams/invigilation/counts": {
        venueOperations: 3,
        openSessions: 1,
        unresolvedIncidents: 1,
      },
      "/api/accommodation/setup/counts": { availableRooms: 1, usableBeds: 2 },
      "/api/accommodation/operations/counts": {
        applications: 3,
        pendingApplications: 2,
        activeWaitlist: 1,
        ratesNeedingAttention: 1,
        billingFailures: 1,
        allocations: { PROPOSED: 1, ALLOCATED: 1, CHECKED_IN: 1, CHECKED_OUT: 1 },
      },
      "/api/dining/setup/counts": { activeHalls: 1, activePlans: 1, draftPlans: 1 },
      "/api/dining/operations/counts": {
        activeAssignments: 1,
        criticalDietaryNeeds: 1,
        admitted: 1,
        denied: 1,
        sessions: { OPEN: 1, PLANNED: 1, CLOSED: 1 },
      },
      "/api/documents/uploads/counts": { statuses: { PENDING: 1, VERIFIED: 1, REJECTED: 1 } },
      "/api/documents/counts": {
        statuses: { REQUESTED: 1, GENERATING: 1, STORED: 1, FAILED: 1 },
        retryAvailable: 1,
      },
      "/api/notifications/summary": {
        active: 1,
        SENT: 1,
        QUEUED: 1,
        RETRY_SCHEDULED: 1,
        PROCESSING: 1,
        FAILED: 1,
        dead: 1,
        delivered: 1,
        bounced: 1,
        unread: 1,
      },
    };
    const request = vi.fn(async (path: string) => {
      if (!(path in responses)) throw new Error(`Unexpected request: ${path}`);
      return responses[path];
    });

    const overview = await loadOperationsOverview({ request });

    expect(overview).toHaveLength(11);
    expect(overview.find((module) => module.key === "dining")?.metrics.map((m) => m.value)).toEqual(
      [1, 1, 1, 1],
    );
    expect(
      overview.find((module) => module.key === "accommodation")?.metrics.map((m) => m.value),
    ).toEqual([1, 2, 3, 2]);
    expect(overview.every((module) => module.available)).toBe(true);
    expect(overview.every((module) => module.metrics.length === 4)).toBe(true);
    expect(overview.find((module) => module.key === "exams-timetabling")?.actions).toEqual(
      expect.arrayContaining([
        expect.objectContaining({ label: "Unresolved incidents", value: 1 }),
      ]),
    );
    expect(overview.find((module) => module.key === "documents")?.actions).toEqual(
      expect.arrayContaining([
        expect.objectContaining({ label: "Retry official records", value: 1 }),
      ]),
    );
    expect(overview.find((module) => module.key === "notifications")?.actions).toEqual(
      expect.arrayContaining([
        expect.objectContaining({ label: "Dead integration events", value: 1 }),
      ]),
    );
    expect(overview.find((module) => module.key === "student-records")?.trend).toEqual([
      { label: "May", value: 1 },
      { label: "Jun", value: 2 },
      { label: "Jul", value: 1 },
    ]);
  });
});

it("loads assessment metrics from a single aggregate without downloading marks or decisions", async () => {
  const request = vi.fn(async () => ({
    activeOfferings: 12,
    approvedSchemes: 9,
    publishedResults: 42400,
    publishedProgression: 3021,
    requestedAmendments: 4,
    pendingProgression: 51,
    batchStatuses: { PUBLISHED: 50 },
  }));
  const snapshot = await loadOperationalDashboard({ request }, "assessment-results");
  expect(request).toHaveBeenCalledExactlyOnceWith("/api/assessment-results/reports/overview");
  expect(snapshot.metrics.map((metric) => metric.value)).toEqual([12, 9, 42400, 3021]);
  expect(snapshot.actions.map((action) => action.value)).toEqual([4, 0, 0, 0, 51]);
  expect(snapshot.distribution).toEqual([{ label: "Published", value: 50 }]);
});

it("shows zero for missing exam, allocation and meal status buckets using only count projections", async () => {
  const request = vi.fn(async (path: string) => {
    if (path.endsWith("/runs/summary")) return {};
    if (path.endsWith("/counts")) return { allocations: {}, sessions: {} };
    throw new Error("Full registers must not be requested by dashboards");
  });
  const [exam, accommodation, dining] = await loadOperationsOverview({ request }, [
    "exams-timetabling",
    "accommodation",
    "dining",
  ]);
  expect(exam?.metrics[2]?.value).toBe(0);
  expect(exam?.actions[1]?.value).toBe(0);
  expect(accommodation?.metrics[3]?.value).toBe(0);
  expect(accommodation?.actions[3]?.value).toBe(0);
  expect(dining?.actions[1]?.value).toBe(0);
  expect(dining?.actions[2]?.value).toBe(0);
});

it("requests workflow counters without downloading task details", async () => {
  const request = vi.fn(async (path: string) => {
    if (path === "/api/core/workflows/tasks/counts") return { COMPLETED: 12500 };
    if (path === "/api/core/reports/overview")
      return {
        inventory: { userCount: 2, roleCount: 3, permissionCount: 8, lookupSetCount: 2 },
        loginSessionsLast24Hours: 2,
        auditEventsLast24Hours: 5,
      };
    throw new Error("Unexpected dashboard request " + path);
  });
  const dashboard = await loadOperationalDashboard({ request }, "core");
  expect(request).toHaveBeenCalledTimes(2);
  expect(dashboard.actions.map((action) => action.value)).toEqual([0, 0]);
  expect(dashboard.distribution.map((status) => status.value)).toEqual([0, 0, 12500, 0]);
});
