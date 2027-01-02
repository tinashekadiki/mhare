// Author: Tinashe K
import { expect, it } from "vitest";
import {
  displayPhone,
  phoneNumber,
  validOptionalPhone,
  zimbabweMobile,
} from "../../utils/phone-number";

it.each(["0771234567", "77 123 4567", "263771234567", "00263771234567", "+263 (77) 123-4567"])(
  "normalizes %s",
  (input) => {
    expect(phoneNumber(input)?.number).toBe("+263771234567");
    expect(zimbabweMobile(input)).toBe(true);
  },
);
it.each([
  "7".repeat(51),
  "077",
  "0700000000",
  "+99912345678",
  "call 0771234567",
  "0771234567 ext 1",
  "++263771234567",
  "+263",
  "12345678901234567890",
])("rejects %s", (input) => {
  expect(validOptionalPhone(input)).toBe(false);
  expect(zimbabweMobile(input)).toBe(false);
});
it("preserves international numbers, Zimbabwe landlines and optional blanks", () => {
  expect(phoneNumber("024 2303211")?.number).toBe("+263242303211");
  expect(phoneNumber("00 44 20 7946 0958")?.number).toBe("+442079460958");
  expect(phoneNumber("+27 82 123 4567")?.number).toBe("+27821234567");
  expect(zimbabweMobile("+27821234567")).toBe(false);
  expect(zimbabweMobile("0242303211")).toBe(false);
  for (const value of [" ", null, undefined, "0771234567"])
    expect(validOptionalPhone(value)).toBe(true);
});

it("displays grouped contacts, preserving historical numbers and marking missing values", () => {
  expect(displayPhone("0771234567")).toBe("+263 77 123 4567");
  expect(displayPhone("+442079460958")).toBe("+44 20 7946 0958");
  expect(displayPhone(" 0700 ")).toBe("0700");
  expect(displayPhone(" ")).toBe("No phone");
  expect(displayPhone(null)).toBe("No phone");
});
