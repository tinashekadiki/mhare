// Author: Tinashe K
export interface RecordAuditChange {
  field: string;
  previous: string | null;
  current: string | null;
}

export interface RecordAuditEntry {
  occurredAt: string;
  actor: string | null;
  action: string;
  reason: string | null;
  changes: RecordAuditChange[];
}

export interface RecordAudit {
  createdAt: string;
  createdBy: string | null;
  updatedAt: string;
  updatedBy: string | null;
  entries: RecordAuditEntry[];
  nextCursor?: string | null;
}
