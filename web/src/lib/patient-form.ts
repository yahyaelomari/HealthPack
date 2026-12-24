import type { components } from '@/api/patient';

export type Patient = components['schemas']['PatientResponse'];
type Request = components['schemas']['RegisterPatientRequest'];

const FIELDS = [
  'firstName',
  'lastName',
  'birthDate',
  'gender',
  'email',
  'phone',
  'line1',
  'line2',
  'city',
  'postalCode',
  'countryCode',
] as const;

/** What stands in the form, all of it text. */
export type PatientValues = Record<(typeof FIELDS)[number], string>;

const fill = (value: (field: (typeof FIELDS)[number]) => string) =>
  Object.fromEntries(FIELDS.map((field) => [field, value(field)])) as PatientValues;

export const EMPTY: PatientValues = { ...fill(() => ''), gender: 'UNKNOWN' };

export const valuesIn = (form: FormData): PatientValues => fill((field) => String(form.get(field) ?? '').trim());

export function valuesOf({ firstName, lastName, birthDate, gender, contact }: Patient): PatientValues {
  const all: Partial<Record<string, string | null>> = {
    ...{ firstName, lastName, birthDate, gender },
    ...{ email: contact.email ?? null, phone: contact.phone ?? null },
    ...contact.address,
  };
  return fill((field) => all[field] ?? '');
}

/** A field that was left empty isn't sent. The service checks the rest. */
export function requestOf({ firstName, lastName, birthDate, gender, email, phone, ...address }: PatientValues): Request {
  const filled = Object.fromEntries(Object.entries(address).filter(([, text]) => text !== ''));
  return {
    firstName,
    lastName,
    birthDate,
    gender: gender as Request['gender'],
    contact: {
      ...(email && { email }),
      ...(phone && { phone }),
      ...(Object.keys(filled).length > 0 && { address: filled }),
    },
  };
}
