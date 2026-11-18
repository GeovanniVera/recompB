import { AbstractControl, ValidationErrors } from '@angular/forms';
import { todayIso } from './date.util';

const ISO_DATE = /^(\d{4})-(\d{2})-(\d{2})$/;

interface DateParts {
  year: number;
  month: number;
  day: number;
}

/** Strictly parses a real calendar day in `YYYY-MM-DD` form. */
function parseIsoDate(iso: string): DateParts | null {
  const match = ISO_DATE.exec(iso);
  if (match === null) {
    return null;
  }
  const year = Number(match[1]);
  const month = Number(match[2]);
  const day = Number(match[3]);
  if (month < 1 || month > 12 || day < 1 || day > 31) {
    return null;
  }
  // UTC at noon keeps the calendar day stable regardless of the host machine's zone.
  const probe = new Date(Date.UTC(year, month - 1, day, 12));
  if (
    probe.getUTCFullYear() !== year ||
    probe.getUTCMonth() !== month - 1 ||
    probe.getUTCDate() !== day
  ) {
    return null;
  }
  return { year, month, day };
}

/**
 * Pure age check. `today` is resolved to the Mexico local calendar day, so the
 * result is deterministic for a given instant and never depends on the host TZ.
 */
export function isAtLeast18(iso: string, today: Date = new Date()): boolean {
  const birth = parseIsoDate(iso);
  const current = parseIsoDate(todayIso(today));
  if (birth === null || current === null) {
    return false;
  }
  let age = current.year - birth.year;
  if (current.month < birth.month || (current.month === birth.month && current.day < birth.day)) {
    age -= 1;
  }
  return age >= 18;
}

/** Reactive Forms validator: valid `YYYY-MM-DD` birth date with age >= 18. */
export function minimumAge18(control: AbstractControl<string | null>): ValidationErrors | null {
  const value = control.value;
  if (value === null || value.trim() === '') {
    return null;
  }
  return isAtLeast18(value) ? null : { minimumAge18: true };
}
