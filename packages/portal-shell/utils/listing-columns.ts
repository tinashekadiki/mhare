// Author: Tinashe K
import { computed, ref, shallowRef, watch } from "vue";
import { registerRecordsById } from "./register-page";

export type ListingRow = Record<string, unknown>;
type Column = { key: string; label: string; hidden?: boolean };
type Relation = { resource: string; fields: string; permissions: string[] };
export type ListingField = Column & {
  group: string;
  source?: string;
  property?: string;
  resource?: string;
};
type Allowed = (permission: string) => boolean;
type Api = Parameters<typeof registerRecordsById>[0];

const links = new Map<string, Relation>();
function link(
  keys: string,
  resource: string,
  fields = "code name status",
  ...permissions: string[]
) {
  for (const key of keys.split(" ")) links.set(key + "Id", { resource, fields, permissions });
}
link(
  "programme preferredProgramme selectedProgramme targetProgramme sourceProgramme",
  "programmes",
);
link("module academicModule", "modules", "code name status creditValue academicLevel");
link("programmeVersion", "programmeVersions", "versionCode effectiveFrom effectiveTo status");
link("programmeLevel", "programmeLevels");
link("programmeType", "programmeTypes");
link(
  "academicUnit owningAcademicUnit unitOwner",
  "academicUnits",
  "code name status academicUnitTypeCode",
);
link("academicUnitType", "academicUnitTypes", "code name status levelOrder leafAllowed");
link("academicYear", "academicYears", "name status startDate endDate");
link("academicPeriod", "academicPeriods", "code name status academicYearName startDate endDate");
link("academicPeriodType", "academicPeriodTypes");
link(
  "intake targetIntake sourceIntake",
  "intakes",
  "code name status academicYearName startsOn endsOn",
);
link("country nationalityCountry", "countries", "code name nationalityName iso3Code");
link(
  "applicationType",
  "applicationTypes",
  "code name",
  "ADMISSIONS_SETUP_MANAGE",
  "ACADEMIC_SETUP_INTAKE_OPEN",
);
link(
  "user createdByUser modifiedByUser assignedUser uploadedByUser verifiedByUser approvedByUser",
  "users",
  "name username",
  "CORE_USER_MANAGE",
);
link("role", "roles", "name code scope", "CORE_ROLE_ASSIGN", "CORE_ROLE_MANAGE");
link("lookupSet", "lookupSets", "name code", "CORE_REFERENCE_MANAGE");
for (const [field, resource] of Object.entries({
  premises: "premises",
  residenceHall: "residenceHalls",
  roomType: "roomTypes",
  room: "rooms",
}))
  link(
    field,
    "/api/accommodation/setup/lookups/" + resource,
    field === "room" ? "code capacity active conditionStatus" : "code name active",
    "ACCOMMODATION_SETUP_READ",
  );
for (const field of ["diningHall", "mealOption", "diningPlan"])
  link(
    field,
    "/api/dining/setup/lookups/" + field + "s",
    field === "diningPlan" ? "code name planVersion" : "code name active",
    "DINING_SETUP_READ",
  );
link("venueType", "/api/exams/setup/lookups/venueTypes", "code name active", "EXAMS_SETUP_READ");

const parentUnit: Relation = {
  resource: "academicUnits",
  fields: "name code status",
  permissions: [],
};
// Only approved display fields from the existing register response can become columns.
// Never offer raw record IDs, identity documents, contact details or arbitrary object paths.
const scalarFields = new Set(
  (
    "name code title status active category type stage outcome priority points credits creditValue totalCredits academicLevel capacity sortOrder levelOrder leafAllowed " +
    "applicationNumber applicantNumber studentNumber moduleCode programmeCode programmeName applicantName displayName applicantCategoryCode " +
    "latestApplicationNumber latestApplicationStatus latestIntakeCode applicationCount profileCompletenessPercentage choiceRank " +
    "createdAt updatedAt lastActivityAt submittedAt approvedAt effectiveFrom effectiveTo startsOn endsOn startDate endDate dueDate publishedAt " +
    "currencyCode baseCurrencyCode amount baseAmount balance paymentState paymentClearanceStatus ratingStatus paymentRequired " +
    "owningAcademicUnitName academicUnitTypeCode programmeTypeName programmeLevelName academicYearName academicPeriodName academicPeriodTypeName " +
    "intakeCode intakeName applicationTypeName applicationTypeCode awardName versionCode parentName minimumDurationPeriods maximumDurationPeriods " +
    "maximumProgrammeChoices curriculumModuleCount programmeLevelCount specificProgrammeCount registrationDate commencementDate orientationDate " +
    "roleCode roleName scope permissionCode permissionName username countryName nationalityName iso2Code iso3Code " +
    "residenceHallCode residenceHallName roomCode roomTypeName diningHallName diningPlanName mealOptionName conditionStatus"
  ).split(" "),
);
const nestedFields = new Set(
  "programmeChoices programmeLevels specificProgrammes programme applicationType intake academicYear academicUnit owningAcademicUnit module country role roles applicant student payment".split(
    " ",
  ),
);
function words(key: string) {
  return key.replace(/([a-z])([A-Z])/g, "$1 $2").toLowerCase();
}
function title(key: string) {
  const label = words(key);
  return label.charAt(0).toUpperCase() + label.slice(1);
}
function records(value: unknown): ListingRow[] {
  return (Array.isArray(value) ? value : [value]).filter(
    (item): item is ListingRow => item !== null && typeof item === "object",
  );
}
function keys(rows: ListingRow[]) {
  return new Set(rows.flatMap((row) => Object.keys(row)));
}
export function listingFields(
  rows: ListingRow[],
  columns: Column[],
  kind: string,
  allowed: Allowed,
): ListingField[] {
  const fields: ListingField[] = columns.map((column) => ({ ...column, group: "Listing" }));
  const declared = new Set(columns.map((column) => column.key));
  const names = keys(rows);
  for (const source of names) {
    if (scalarFields.has(source) && !declared.has(source))
      fields.push({ key: "extra_" + source, label: title(source), source, group: "More fields" });
    if (nestedFields.has(source)) {
      for (const property of keys(rows.flatMap((row) => records(row[source])))) {
        if (scalarFields.has(property))
          fields.push({
            key: "list_" + source + "_" + property,
            label: title(source) + " " + words(property),
            group: title(source),
            source,
            property,
          });
      }
    }
    const relation =
      source === "parentId" && kind === "academic-units" ? parentUnit : links.get(source);
    if (!relation || (relation.permissions.length && !relation.permissions.some(allowed))) continue;
    const prefix = source.slice(0, -2);
    for (const property of relation.fields.split(" ")) {
      const flat = prefix + property.charAt(0).toUpperCase() + property.slice(1);
      if (names.has(flat) && (declared.has(flat) || scalarFields.has(flat))) continue;
      fields.push({
        key: "link_" + source + "_" + property,
        label: title(prefix) + " " + words(property),
        group: title(prefix),
        source,
        property,
        resource: relation.resource,
      });
    }
  }
  return fields;
}
function display(value: unknown): string {
  if (typeof value === "boolean") return value ? "Yes" : "No";
  return typeof value === "number" || typeof value === "string" ? String(value) : "";
}

export function useListingColumns(
  columns: () => Column[],
  rows: () => ListingRow[],
  controlled: () => string[] | undefined,
  kind: () => string,
  change: (keys: string[]) => void,
  api: Api,
  subject: () => string,
  allowed: Allowed,
) {
  const fields = computed(() => listingFields(rows(), columns(), kind(), allowed));
  const index = computed(() => new Map(fields.value.map((field) => [field.key, field])));
  const base = computed(() =>
    columns()
      .filter((c) => !c.hidden)
      .map((c) => c.key),
  );
  const storageKey = computed(() =>
    subject() && typeof location !== "undefined"
      ? "emhare.columns.1:" +
        subject() +
        ":" +
        (kind() || location.pathname) +
        ":" +
        columns()
          .map((c) => c.key)
          .join(",")
      : "",
  );
  const selection = ref<string[]>([]);
  watch(
    storageKey,
    (key) => {
      selection.value = [];
      if (!key) return;
      try {
        const stored: unknown = JSON.parse(localStorage.getItem(key) ?? "[]");
        if (Array.isArray(stored))
          selection.value = stored.filter((value) => typeof value === "string");
      } catch {
        /* Browser storage may be disabled. */
      }
    },
    { immediate: true },
  );
  // A register may seed its default keys in the parent. An explicitly applied view still wins.
  const initial = controlled();
  const visible = computed(() => {
    const current = controlled();
    const requested =
      current === initial && selection.value.length
        ? selection.value
        : (current ?? selection.value);
    const valid = requested.filter((key) => index.value.has(key));
    return valid.length ? valid : base.value;
  });
  function select(requested: string[]) {
    selection.value = requested;
    if (storageKey.value)
      try {
        if (requested.length) localStorage.setItem(storageKey.value, JSON.stringify(requested));
        else localStorage.removeItem(storageKey.value);
      } catch {
        /* Keep the view usable without storage. */
      }
    change(requested.length ? requested : base.value);
  }

  const related = shallowRef(new Map<string, Map<string, ListingRow>>());
  const loading = ref(false),
    failed = ref(false),
    refresh = ref(0);
  const requests = computed(() => {
    const groups = new Map<string, Set<string>>();
    for (const key of visible.value) {
      const field = index.value.get(key)!;
      if (!field.resource) continue;
      const ids = groups.get(field.resource) ?? new Set<string>();
      for (const row of rows()) {
        const id = row[field.source!];
        if (typeof id === "string" && id && !id.includes(",")) ids.add(id);
      }
      if (ids.size) groups.set(field.resource, ids);
    }
    return Array.from(groups, ([resource, ids]) => ({ resource, ids: [...ids] }));
  });
  watch(
    [() => JSON.stringify(requests.value), refresh, subject],
    async (_, __, onCleanup) => {
      let stale = false;
      onCleanup(() => {
        stale = true;
      });
      related.value = new Map();
      failed.value = false;
      loading.value = requests.value.length > 0;
      await Promise.all(
        requests.value.map(async ({ resource, ids }) => {
          try {
            const page = await registerRecordsById<ListingRow>(api, resource, ids);
            if (!stale)
              related.value = new Map(related.value).set(
                resource,
                new Map(page.map((row) => [String(row.id), row])),
              );
          } catch {
            if (!stale) failed.value = true;
          }
        }),
      );
      if (!stale) loading.value = false;
    },
    { immediate: true },
  );
  function read(row: ListingRow, key: string) {
    const field = index.value.get(key);
    if (!field?.source) return "—";
    const value = row[field.source];
    const property = field.property;
    if (!property) return display(value) || "—";
    if (field.resource)
      return display(related.value.get(field.resource)?.get(String(value))?.[property]) || "—";
    return (
      records(value)
        .map((item) => display(item[property]))
        .filter(Boolean)
        .join(", ") || "—"
    );
  }
  return { fields, visible, select, read, loading, failed, retry: () => refresh.value++ };
}

export function usePortalListing(
  columns: () => Column[],
  rows: () => ListingRow[],
  controlled: () => string[] | undefined,
  kind: () => string,
  change: (keys: string[]) => void,
) {
  const api = typeof useEmhareApi === "function" ? useEmhareApi() : undefined;
  const auth = typeof useEmhareAuth === "function" ? useEmhareAuth() : undefined;
  return useListingColumns(
    columns,
    rows,
    controlled,
    kind,
    change,
    api!,
    () => auth?.currentUserProfile?.value?.user?.id ?? "",
    (permission) => auth?.hasPermission?.(permission) ?? false,
  );
}
