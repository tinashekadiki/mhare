// Author: Tinashe K

export function openCurriculumVersionUpdates(programmeId: string) {
  return typeof BroadcastChannel === "function"
    ? new BroadcastChannel(`emhare:curriculum-version-updates:${programmeId}`)
    : undefined;
}

export function notifyCurriculumVersionApproved(programmeId: string) {
  const updates = openCurriculumVersionUpdates(programmeId);
  if (!updates) return;
  updates.postMessage(null);
  updates.close();
}
