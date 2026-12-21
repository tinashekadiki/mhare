// Author: Tinashe K
export const tasksChangedEvent = "emhare:tasks-changed";

export function notifyTasksChanged() {
  window.dispatchEvent(new Event(tasksChangedEvent));
}
