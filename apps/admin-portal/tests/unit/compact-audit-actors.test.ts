// Author: Tinashe K
import { describe, expect, it, vi } from "vitest";
import { resolveAuditActorNames } from "../../utils/compact-audit-actors";

const audit = {
  createdAt: "2026-12-01T08:30:00Z",
  createdBy: "local",
  updatedAt: "2026-12-01T09:00:00Z",
  updatedBy: "realm",
  entries: [
    {
      actor: "editor",
      occurredAt: "2026-12-01T09:00:00Z",
      action: "Updated",
      reason: null,
      changes: [],
    },
    {
      actor: null,
      occurredAt: "2026-12-01T08:45:00Z",
      action: "Imported",
      reason: null,
      changes: [],
    },
  ],
};
const currentUser = { id: "local", keycloakUserId: "realm", displayName: "Current Operator" };

describe("Compact audit actor names", () => {
  it("uses the signed-in name for both identity IDs and looks up only remaining actors", async () => {
    const lookup = vi.fn().mockResolvedValue({ editor: "Another Operator" });
    await expect(
      resolveAuditActorNames(audit, { currentUser, canReadDirectory: true, lookup }),
    ).resolves.toEqual({
      local: "Current Operator",
      realm: "Current Operator",
      editor: "Another Operator",
    });
    expect(lookup).toHaveBeenCalledExactlyOnceWith(["editor"]);
  });

  it("leaves the signed-in user out when their ID does not appear in the record", async () => {
    const lookup = vi.fn().mockResolvedValue({ editor: "Another Operator" });
    const otherHistory = { ...audit, createdBy: null, updatedBy: null };
    const names = await resolveAuditActorNames(otherHistory, {
      currentUser,
      canReadDirectory: true,
      lookup,
    });
    expect(names).toEqual({ editor: "Another Operator" });
    expect(lookup).toHaveBeenCalledExactlyOnceWith(["editor"]);
  });

  it("preserves recorded IDs when the directory is restricted or unavailable", async () => {
    const lookup = vi.fn().mockRejectedValue(new Error("Unavailable"));
    await expect(
      resolveAuditActorNames(audit, { canReadDirectory: false, lookup }),
    ).resolves.toEqual({});
    expect(lookup).not.toHaveBeenCalled();
    await expect(
      resolveAuditActorNames(audit, { canReadDirectory: true, lookup }),
    ).resolves.toEqual({});
  });

  it("splits large histories into bounded requests without losing later names", async () => {
    const lookup = vi.fn(async (ids: string[]) =>
      Object.fromEntries(ids.map((id) => [id, "Operator"])),
    );
    const history = {
      ...audit,
      entries: Array.from({ length: 52 }, (_, index) => ({
        ...audit.entries[0]!,
        actor: "actor" + index,
      })),
    };
    const names = await resolveAuditActorNames(history, { canReadDirectory: true, lookup });
    expect(lookup.mock.calls.map(([ids]) => ids.length)).toEqual([50, 4]);
    expect(names.actor51).toBe("Operator");
  });
});
