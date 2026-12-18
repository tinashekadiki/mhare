// Author: Tinashe K
export const catalogueImportPermissions = [
  "ACADEMIC_SETUP_UNIT_TYPE_CREATE",
  "ACADEMIC_SETUP_UNIT_CREATE",
  "ACADEMIC_SETUP_PROGRAMME_LEVEL_CREATE",
  "ACADEMIC_SETUP_PROGRAMME_TYPE_CREATE",
  "ACADEMIC_SETUP_MODULE_CREATE",
  "ACADEMIC_SETUP_PROGRAMME_CREATE",
  "ACADEMIC_SETUP_PROGRAMME_UPDATE",
  "ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE",
  "ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE",
];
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
