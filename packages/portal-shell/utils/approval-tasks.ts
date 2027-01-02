// Author: Tinashe K
export const approvalSources: Record<string, { label: string; permissions: string[] }> = {
  academic: {
    label: "Academic Setup",
    permissions: ["ACADEMIC_REGISTRATION_RULE_APPROVE", "ACADEMIC_SETUP_PROGRAMME_VERSION_APPROVE"],
  },
  accommodation: {
    label: "Accommodation",
    permissions: [
      "ACCOMMODATION_ALLOCATION_APPROVE",
      "ACCOMMODATION_APPLICATION_PERIOD_DECIDE",
      "ACCOMMODATION_RATE_DECIDE",
    ],
  },
  admissions: {
    label: "Admissions",
    permissions: [
      "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
      "ADMISSIONS_REFERENCE_VERIFY",
      "ADMISSIONS_QUALIFICATION_VERIFY",
      "ADMISSIONS_RESEARCH_QUALIFICATION_VERIFY",
      "DOCUMENTS_RESEARCH_APPLICATION_EVIDENCE_VERIFY",
      "ADMISSIONS_APPLICATION_REVIEW",
      "ADMISSIONS_APPLICATION_WITHDRAW",
      "ADMISSIONS_CHOICE_CHANGE_DECIDE",
      "ADMISSIONS_DECISION_CORRECTION_APPROVE",
      "ADMISSIONS_DECISION_MAKE",
      "ADMISSIONS_SETUP_MANAGE",
      "FINANCE_ADMISSION_CORRECTION_CONFIRM",
      "STUDENT_RECORDS_ADMISSION_CORRECTION_CONFIRM",
    ],
  },
  "assessment-results": {
    label: "Assessment and Results",
    permissions: [
      "ASSESSMENT_RESULTS_AMENDMENT_APPROVE",
      "ASSESSMENT_RESULTS_AMENDMENT_DECIDE",
      "ASSESSMENT_RESULTS_BATCH_DECIDE",
      "ASSESSMENT_RESULTS_DECISION_DECIDE",
      "ASSESSMENT_RESULTS_GRADING_APPROVE",
      "ASSESSMENT_RESULTS_RULE_SET_APPROVE",
      "ASSESSMENT_RESULTS_SCHEME_APPROVE",
    ],
  },
  communications: { label: "Communications", permissions: ["COMMUNICATIONS_APPROVE"] },
  core: {
    label: "Core and Identity",
    permissions: ["CORE_AUTHORIZATION_APPROVE", "CORE_WORKFLOW_TASK"],
  },
  dining: {
    label: "Dining",
    permissions: ["DINING_ASSIGNMENT_DECIDE", "DINING_PLAN_DECIDE", "DINING_SESSION_RECONCILE"],
  },
  documents: {
    label: "Documents",
    permissions: ["ADMISSIONS_APPLICATION_REVIEW", "DOCUMENTS_APPLICATION_EVIDENCE_VERIFY"],
  },
  exams: {
    label: "Exams and Timetabling",
    permissions: [
      "EXAMS_INCIDENT_DECIDE",
      "EXAMS_REQUIREMENT_APPROVE",
      "EXAMS_SESSION_APPROVE",
      "EXAMS_TIMETABLE_DECIDE",
    ],
  },
  finance: {
    label: "Finance",
    permissions: [
      "FINANCE_BILLING_EVENT_APPROVE",
      "FINANCE_BILLING_POLICY_APPROVE",
      "FINANCE_CLEARANCE_POLICY_APPROVE",
      "FINANCE_CREDIT_NOTE_POST",
      "FINANCE_EXCHANGE_RATE_APPROVE",
      "FINANCE_FEE_CATALOGUE_APPROVE",
      "FINANCE_FEE_PRICE_APPROVE",
      "FINANCE_FEE_STRUCTURE_APPROVE",
      "FINANCE_PAYMENT_RECONCILE",
      "FINANCE_STUDENT_DISCOUNT_APPROVE",
    ],
  },
  notifications: { label: "Notifications", permissions: ["NOTIFICATIONS_TEMPLATE_DECIDE"] },
  "student-records": {
    label: "Student Records",
    permissions: [
      "STUDENT_RECORDS_AMENDMENT_APPROVE",
      "STUDENT_RECORDS_LIFECYCLE_APPROVE",
      "STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE",
      "STUDENT_RECORDS_REGISTRATION_WINDOW_APPROVE",
      "STUDENT_RECORDS_TRANSFER_CREDIT_EVALUATE",
      "STUDENT_RECORDS_TRANSFER_DEPARTMENT_DECIDE",
      "STUDENT_RECORDS_TRANSFER_EXECUTE",
      "STUDENT_RECORDS_TRANSFER_FACULTY_DECIDE",
    ],
  },
};
export function permittedApprovalSources(hasPermission: (code: string) => boolean) {
  return Object.keys(approvalSources).filter((source) =>
    approvalSources[source]!.permissions.some(hasPermission),
  );
}
