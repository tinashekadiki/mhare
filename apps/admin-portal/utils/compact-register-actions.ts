// Author: Tinashe K
export type CompactAction = "edit" | "delete";

interface ActionRule {
  permission: string;
  label: string;
  status?: string;
}

const editPermissions: Record<string, string> = {
  "academic-units": "ACADEMIC_SETUP_UNIT_UPDATE",
  "academic-unit-types": "ACADEMIC_SETUP_UNIT_TYPE_UPDATE",
  "academic-years": "ACADEMIC_SETUP_YEAR_UPDATE",
  "academic-period-types": "ACADEMIC_SETUP_PERIOD_TYPE_UPDATE",
  "academic-periods": "ACADEMIC_SETUP_PERIOD_UPDATE",
  intakes: "ACADEMIC_SETUP_INTAKE_UPDATE",
  "programme-levels": "ACADEMIC_SETUP_PROGRAMME_LEVEL_UPDATE",
  "programme-types": "ACADEMIC_SETUP_PROGRAMME_TYPE_UPDATE",
  "curriculum-modules": "ACADEMIC_SETUP_CURRICULUM_MODULE_UPDATE",
  "application-types": "ADMISSIONS_SETUP_MANAGE",
  "accommodation-premises": "ACCOMMODATION_PREMISE_UPDATE",
  "accommodation-room-types": "ACCOMMODATION_ROOM_TYPE_UPDATE",
  "residence-halls": "ACCOMMODATION_RESIDENCE_HALL_UPDATE",
  "accommodation-rooms": "ACCOMMODATION_ROOM_UPDATE",
  "accommodation-application-periods": "ACCOMMODATION_APPLICATION_PERIOD_UPDATE",
  "dining-halls": "DINING_HALL_UPDATE",
  "meal-options": "DINING_OPTION_UPDATE",
  "meal-service-times": "DINING_TIME_UPDATE",
  "dining-hall-assignment-rules": "DINING_ASSIGNMENT_RULE_UPDATE",
  "dining-attendants": "DINING_ATTENDANT_ASSIGNMENT_UPDATE",
  "notification-templates": "NOTIFICATIONS_TEMPLATE_UPDATE",
  "notification-consents": "NOTIFICATIONS_CONSENT_RECORD",
  "platform-users": "CORE_USER_MANAGE",
  countries: "CORE_REFERENCE_MANAGE",
  "lookup-sets": "CORE_REFERENCE_MANAGE",
  "lookup-values": "CORE_REFERENCE_MANAGE",
};

const deleteRules: Record<string, ActionRule> = {
  "academic-units": { permission: "ACADEMIC_SETUP_UNIT_DELETE", label: "Delete" },
  "curriculum-modules": {
    permission: "ACADEMIC_SETUP_CURRICULUM_MODULE_DELETE",
    label: "Remove",
    status: "DRAFT",
  },
  "platform-users": { permission: "CORE_USER_MANAGE", label: "Disable user" },
  countries: { permission: "CORE_REFERENCE_MANAGE", label: "Delete" },
  "lookup-sets": { permission: "CORE_REFERENCE_MANAGE", label: "Delete" },
  "lookup-values": { permission: "CORE_REFERENCE_MANAGE", label: "Delete" },
};

export function compactActionRule(kind: string, action: CompactAction): ActionRule | undefined {
  if (action === "delete") return Object.hasOwn(deleteRules, kind) ? deleteRules[kind] : undefined;
  if (!Object.hasOwn(editPermissions, kind)) return;
  return {
    permission: editPermissions[kind]!,
    label: "Edit",
    status:
      kind === "notification-templates" || kind === "curriculum-modules" ? "DRAFT" : undefined,
  };
}

export interface CompactWorkflowAction {
  id: string;
  label: string;
  permission?: string | string[];
  match?: Record<string, string | string[]>;
  mode?: "download" | "check-ecocash";
}

type ActionFacts = Record<string, string | null | undefined>;
const stateChange = (
  id: string,
  label: string,
  permission: string,
  status: string,
): CompactWorkflowAction => ({ id, label, permission, match: { Status: status } });
const lifecycle = (permission: string, label = "Activate") => [
  stateChange("activate", label, permission, "DRAFT"),
  stateChange("retire", "Retire", permission, "ACTIVE"),
];
const decision = (permission: string, status: string, approve = "Approve") => [
  stateChange("approve", approve, permission, status),
  stateChange("reject", "Reject", permission, status),
];
const payment = (id: string, label: string, permission: string, match: Record<string, string>) => ({
  id,
  label,
  permission,
  match: { Reversed: "false", ...match },
});
const pendingPayment = { "Reconciliation status": "PENDING", "Rating status": "RATED" };
const assignedPayment = { "Reconciliation status": "RECONCILED", "In suspense": "false" };

const workflows: Record<string, CompactWorkflowAction[]> = {
  "fee-structures": [
    {
      ...stateChange("activate", "Verify and activate", "FINANCE_FEE_STRUCTURE_APPROVE", "DRAFT"),
      match: { Status: "DRAFT", "Has unrated lines": "false" },
    },
    stateChange("retire", "Retire", "FINANCE_FEE_STRUCTURE_APPROVE", "ACTIVE"),
    {
      id: "application-types",
      label: "Link to application types",
      match: { Status: "ACTIVE", "Fee context": "APPLICATION" },
    },
  ],
  "fee-catalogues": [
    stateChange("activate", "Activate", "FINANCE_FEE_CATALOGUE_APPROVE", "DRAFT"),
    stateChange("add-price", "Add price", "FINANCE_FEE_PRICE_CREATE", "ACTIVE"),
  ],
  "fee-rules": [
    stateChange("rate", "Apply rate", "FINANCE_FEE_PRICE_RATE", "PENDING_RATE"),
    stateChange("approve", "Approve", "FINANCE_FEE_PRICE_APPROVE", "DRAFT"),
    stateChange("retire", "Retire price", "FINANCE_FEE_PRICE_APPROVE", "APPROVED"),
  ],
  "student-discount-rules": lifecycle("FINANCE_STUDENT_DISCOUNT_APPROVE"),
  "billing-events": [
    ...decision("FINANCE_BILLING_EVENT_APPROVE", "PENDING_APPROVAL"),
    stateChange("prepare-invoice", "Prepare invoice", "FINANCE_INVOICE_POST", "APPROVED"),
  ],
  "billing-policies": lifecycle("FINANCE_BILLING_POLICY_APPROVE"),
  "exchange-rates": [
    stateChange("approve", "Approve", "FINANCE_EXCHANGE_RATE_APPROVE", "DRAFT"),
    stateChange("retire", "Retire", "FINANCE_EXCHANGE_RATE_APPROVE", "ACTIVE"),
  ],
  "student-payments": [
    payment("rate", "Apply rate", "FINANCE_PAYMENT_APPLY_RATE", {
      "Reconciliation status": "PENDING",
      "Rating status": "UNRATED",
    }),
    payment("reconcile", "Reconcile payment", "FINANCE_PAYMENT_RECONCILE", pendingPayment),
    payment("reject", "Reject evidence", "FINANCE_PAYMENT_RECONCILE", pendingPayment),
    payment("resolve-suspense", "Resolve suspense", "FINANCE_PAYMENT_SUSPENSE_RESOLVE", {
      "Reconciliation status": "RECONCILED",
      "In suspense": "true",
    }),
    payment("allocate", "Allocate to invoice", "FINANCE_PAYMENT_ALLOCATE", assignedPayment),
    payment("reverse", "Reverse payment", "FINANCE_PAYMENT_REVERSE", assignedPayment),
  ],
  "payment-allocations": [
    {
      id: "reverse",
      label: "Reverse allocation",
      permission: "FINANCE_PAYMENT_ALLOCATION_REVERSE",
      match: { Reversed: "false" },
    },
  ],
  "credit-notes": [stateChange("post", "Verify and post", "FINANCE_CREDIT_NOTE_POST", "DRAFT")],
  "clearance-policies": lifecycle("FINANCE_CLEARANCE_POLICY_APPROVE"),
  "student-finance-accounts": [
    {
      id: "statement",
      label: "Open account statement",
      permission: "FINANCE_STUDENT_ACCOUNT_READ",
    },
  ],
  "official-documents": [
    {
      ...stateChange("open-file", "Open document", "DOCUMENTS_OFFICIAL_READ", "STORED"),
      mode: "download",
    },
    {
      id: "retry",
      label: "Retry generation",
      permission: "DOCUMENTS_OFFICIAL_MANAGE",
      match: { Status: "FAILED", "Retry available": "true" },
    },
  ],
  "uploaded-documents": [
    { id: "open-file", label: "Open evidence", mode: "download" },
    { id: "review", label: "Review decision", match: { "Review available": "true" } },
  ],
  "dining-plans": lifecycle("DINING_PLAN_DECIDE"),
  "accommodation-application-periods": [
    stateChange(
      "open-applications",
      "Open applications",
      "ACCOMMODATION_APPLICATION_PERIOD_DECIDE",
      "DRAFT",
    ),
    stateChange(
      "close-applications",
      "Close applications",
      "ACCOMMODATION_APPLICATION_PERIOD_DECIDE",
      "APPLICATION_OPEN",
    ),
    stateChange(
      "activate-allocation",
      "Activate allocation",
      "ACCOMMODATION_APPLICATION_PERIOD_DECIDE",
      "APPLICATION_CLOSED",
    ),
    stateChange(
      "close-period",
      "Close period",
      "ACCOMMODATION_APPLICATION_PERIOD_DECIDE",
      "ALLOCATION_ACTIVE",
    ),
  ],
  "exam-sessions": [
    stateChange("add-slot", "Add slot", "EXAMS_SLOT_CREATE", "DRAFT"),
    stateChange("approve", "Approve session", "EXAMS_SESSION_APPROVE", "DRAFT"),
  ],
  "exam-venues": [
    { id: "add-availability", label: "Add availability", permission: "EXAMS_AVAILABILITY_CREATE" },
  ],
  "module-exam-requirements": [
    stateChange("approve", "Approve requirement", "EXAMS_REQUIREMENT_APPROVE", "DRAFT"),
  ],
  "exam-timetable-runs": [
    stateChange("review", "Review", "EXAMS_TIMETABLE_DECIDE", "GENERATED"),
    stateChange("approve", "Approve", "EXAMS_TIMETABLE_DECIDE", "REVIEWED"),
    stateChange("publish", "Publish", "EXAMS_TIMETABLE_DECIDE", "APPROVED"),
    {
      id: "reject",
      label: "Reject",
      permission: "EXAMS_TIMETABLE_DECIDE",
      match: { Status: ["GENERATED", "REVIEWED", "APPROVED"] },
    },
  ],
  "mark-amendments": [
    stateChange(
      "approve",
      "Approve new revision",
      "ASSESSMENT_RESULTS_AMENDMENT_APPROVE",
      "REQUESTED",
    ),
    stateChange("reject", "Reject", "ASSESSMENT_RESULTS_AMENDMENT_REJECT", "REQUESTED"),
  ],
  "grading-schemes": [
    stateChange("approve", "Approve scheme", "ASSESSMENT_RESULTS_GRADING_APPROVE", "DRAFT"),
  ],
  "progression-rule-sets": [
    stateChange("approve", "Approve rule set", "ASSESSMENT_RESULTS_RULE_SET_APPROVE", "DRAFT"),
  ],
  "result-batches": [
    stateChange("submit", "Submit for moderation", "ASSESSMENT_RESULTS_BATCH_DECIDE", "DRAFT"),
    stateChange("moderate", "Record moderation", "ASSESSMENT_RESULTS_BATCH_DECIDE", "SUBMITTED"),
    stateChange("approve", "Approve results", "ASSESSMENT_RESULTS_BATCH_DECIDE", "MODERATED"),
    stateChange("publish", "Publish results", "ASSESSMENT_RESULTS_BATCH_DECIDE", "APPROVED"),
  ],
  "application-payment-references": [
    stateChange(
      "bank-reconciliation",
      "Reconcile bank payment",
      "FINANCE_APPLICATION_PAYMENT_CONFIRM",
      "PENDING",
    ),
  ],
  "student-registrations": [
    {
      id: "complete",
      label: "Complete registration",
      permission: "STUDENT_RECORDS_REGISTRATION_MANAGE",
      match: { Status: ["DRAFT", "SUBMITTED", "ACADEMIC_APPROVED"] },
    },
    {
      id: "reject",
      label: "Reject registration",
      permission: [
        "STUDENT_RECORDS_REGISTRATION_MANAGE",
        "STUDENT_RECORDS_REGISTRATION_ACADEMIC_REVIEW",
      ],
      match: { Status: ["SUBMITTED", "ACADEMIC_APPROVED"] },
    },
    {
      id: "refresh-clearance",
      label: "Refresh Finance clearance",
      permission: "STUDENT_RECORDS_REGISTRATION_MANAGE",
      match: {
        Status: ["DRAFT", "SUBMITTED", "ACADEMIC_APPROVED"],
        "Finance clearance requested": "true",
      },
    },
  ],
  "ecocash-attempts": [
    {
      id: "check-ecocash",
      label: "Check with EcoCash",
      permission: "FINANCE_APPLICATION_PAYMENT_CONFIRM",
      match: { State: ["PENDING", "TIMEOUT", "RECONCILIATION_REQUIRED"] },
      mode: "check-ecocash",
    },
  ],
  "notification-templates": lifecycle("NOTIFICATIONS_TEMPLATE_DECIDE"),
  "notification-requests": [
    stateChange("retry", "Retry", "NOTIFICATIONS_NOTIFICATION_RETRY", "FAILED"),
    {
      id: "cancel",
      label: "Cancel",
      permission: "NOTIFICATIONS_NOTIFICATION_CANCEL",
      match: { Status: ["QUEUED", "RETRY_SCHEDULED", "SUPPRESSED", "FAILED"] },
    },
  ],
  "notification-event-inbox": [stateChange("retry", "Retry", "NOTIFICATIONS_EVENT_RETRY", "DEAD")],
};

export function compactWorkflowAction(kind: string, id: string) {
  return Object.hasOwn(workflows, kind)
    ? workflows[kind]!.find((action) => action.id === id)
    : undefined;
}

export function compactWorkflowPermitted(
  action: CompactWorkflowAction,
  hasPermission: (code: string) => boolean,
) {
  const permission = action.permission;
  if (!permission) return true;
  return Array.isArray(permission) ? permission.some(hasPermission) : hasPermission(permission);
}

export function compactWorkflowAvailable(
  action: CompactWorkflowAction,
  facts: ActionFacts,
  hasPermission: (code: string) => boolean,
) {
  return (
    compactWorkflowPermitted(action, hasPermission) &&
    Object.entries(action.match ?? {}).every(([field, value]) =>
      Array.isArray(value) ? value.some((state) => state === facts[field]) : facts[field] === value,
    )
  );
}

export function compactWorkflowActions(
  kind: string,
  facts: ActionFacts,
  hasPermission: (code: string) => boolean,
) {
  return Object.hasOwn(workflows, kind)
    ? workflows[kind]!.filter((action) => compactWorkflowAvailable(action, facts, hasPermission))
    : [];
}
