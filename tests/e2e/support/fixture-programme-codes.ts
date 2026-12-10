// Author: Tinashe K
type ProgrammePrefix = "PG" | "PH" | "UG" | "ED" | "MBA";

/** Use inside the fixture transaction after locking programmes. Codes can remain reserved by soft-deleted rows. */
export function availableProgrammeCode(prefix: ProgrammePrefix, runSuffix: string) {
  const width = 5 - prefix.length;
  const capacity = 16 ** width;
  const start = Number.parseInt(runSuffix.slice(0, width), 16);
  if (!Number.isInteger(start)) throw new Error("A hexadecimal fixture suffix is required.");
  return `(SELECT candidate.code
    FROM generate_series(0, ${capacity - 1}) AS offsets(distance)
    CROSS JOIN LATERAL (SELECT '${prefix}' || upper(lpad(to_hex((${start} + distance) % ${capacity}), ${width}, '0')) AS code) AS candidate
    WHERE NOT EXISTS (SELECT 1 FROM programmes existing WHERE existing.code = candidate.code)
    ORDER BY distance LIMIT 1)`;
}
