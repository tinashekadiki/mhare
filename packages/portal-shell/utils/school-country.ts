// Author: Tinashe K
const regionNames = new Intl.DisplayNames("en", { type: "region", fallback: "none" });

export function schoolCountryName(code: string, countries: { iso2Code: string; name: string }[]) {
  const country = countries.find((item) => item.iso2Code === code);
  if (country) return country.name;
  // The staff case view receives the stored ISO code without the applicant catalogue.
  return /^[A-Z]{2}$/.test(code) ? (regionNames.of(code) ?? code) : code;
}
