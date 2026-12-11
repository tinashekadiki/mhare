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
