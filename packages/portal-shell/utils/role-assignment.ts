// Author: Tinashe K
export type RoleScopeSlot = {
  slotKey: string;
  scopeType: "INSTITUTION" | "SELF" | "ACADEMIC_UNIT";
  required: boolean;
  description?: string;
};
export type PublishedRoleVersion = {
  status: string;
  scopeSlots: RoleScopeSlot[];
  grants: Array<{ capabilityName?: string; capabilityCode: string; scopeSlotKey: string }>;
};
export function defaultBindings(slots: RoleScopeSlot[]): Record<string, string> {
  return Object.fromEntries(
    slots
      .filter((slot) => slot.scopeType !== "ACADEMIC_UNIT")
      .map((slot) => [slot.slotKey, slot.scopeType]),
  );
}
export function missingUnit(slots: RoleScopeSlot[], bindings: Record<string, string>) {
  return slots.some(
    (slot) => slot.required && slot.scopeType === "ACADEMIC_UNIT" && !bindings[slot.slotKey],
  );
}

export function sameBindings(left: Record<string, string>, right: Record<string, string>) {
  return (
    Object.keys(left).length === Object.keys(right).length &&
    Object.entries(left).every(([key, value]) => right[key] === value)
  );
}

export function publishedRoleLabel(role: { name: string; code: string }) {
  return [role.name, role.code].join(" · ");
}

export type UserRoleChanges = {
  invalid: boolean;
  removals: string[];
  originalRemovals?: string[];
  selections: Array<{
    assignmentId?: string;
    roleBundleId: string;
    scopeBindings: Record<string, string>;
    endsAt: string | null;
  }>;
};
