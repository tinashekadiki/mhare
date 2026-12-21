// Author: Tinashe K
export { catalogueImportPermissions } from "@emhare/portal-shell/utils/import-jobs";
export interface CatalogueTemplate {
  path: string;
  label: string;
  permission: string;
  columns: string[];
  exampleCsv: string;
}
interface CatalogueRowIssue {
  row: number;
  code: string;
  message: string;
  existingCode: boolean;
}
export interface CatalogueImportResult {
  errors?: CatalogueRowIssue[];
  skipped?: CatalogueRowIssue[];
  mode: "PREVIEW" | "APPLY";
  digest: string;
  rowCount: number;
  sample: Record<string, string>[];
}
