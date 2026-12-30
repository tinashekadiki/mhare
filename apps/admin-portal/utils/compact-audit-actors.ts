// Author: Tinashe K
import type { RecordAudit } from "@emhare/portal-shell/types/record-audit";

interface AuditActorDirectory {
  currentUser?: { id: string; keycloakUserId: string; displayName: string };
  canReadDirectory: boolean;
  lookup: (ids: string[]) => Promise<Record<string, string>>;
}

export async function resolveAuditActorNames(history: RecordAudit, directory: AuditActorDirectory) {
  return resolveActorNamesById(
    [history.createdBy, history.updatedBy, ...history.entries.map(({ actor }) => actor)],
    directory,
  );
}

export async function resolveActorNamesById(
  actorIds: (string | null)[],
  directory: AuditActorDirectory,
) {
  const ids = new Set(actorIds);
  const names: Record<string, string> = {};
  const user = directory.currentUser;
  if (user) {
    for (const id of [user.id, user.keycloakUserId]) {
      if (ids.delete(id)) names[id] = user.displayName;
    }
  }
  if (!directory.canReadDirectory) return names;
  const recordedIds = [...ids].filter((id): id is string => Boolean(id));
  for (let index = 0; index < recordedIds.length; index += 50) {
    const batch = recordedIds.slice(index, index + 50);
    try {
      Object.assign(names, await directory.lookup(batch));
    } catch {
      // Audit history stays readable using the recorded actor IDs.
    }
  }
  return names;
}
