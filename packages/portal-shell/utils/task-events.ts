// Author: Tinashe K
export const tasksChangedEvent = "emhare:tasks-changed";

export function notifyTasksChanged() {
  window.dispatchEvent(new Event(tasksChangedEvent));
}

export const approvalsChangedEvent = "emhare:approvals-changed";
export function notifyApprovalMutation(path: string) {
  const service = path.split("/")[2];
  window.dispatchEvent(new CustomEvent(approvalsChangedEvent, { detail: service }));
}
