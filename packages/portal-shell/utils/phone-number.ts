// Author: Tinashe K
import { parsePhoneNumberFromString, type CountryCode } from "libphonenumber-js/max";

type Contact = string | null | undefined;

export function phoneNumber(value: Contact, country: CountryCode = "ZW") {
  const input = value?.trim();
  if (!input || input.length > 50 || !/^\+?[0-9().\p{Zs}-]+$/u.test(input)) return;
  const number = parsePhoneNumberFromString(input.replace(/^00/, "+"), {
    defaultCountry: country,
    extract: false,
  });
  if (number?.isValid() && number.number.length <= 16) return number;
}

export function validOptionalPhone(value: Contact) {
  return !value?.trim() || !!phoneNumber(value);
}

export function zimbabweMobile(value: Contact) {
  const number = phoneNumber(value);
  return number?.country === "ZW" && number.getType() === "MOBILE";
}

// Retain historical contact details even if the number cannot be parsed.
export function displayPhone(value: Contact) {
  return phoneNumber(value)?.formatInternational() ?? (value?.trim() || "No phone");
}
