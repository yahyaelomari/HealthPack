import type { Metadata } from 'next';
import type { Practitioner } from '@/lib/appointments';
import { specialtyName } from '@/lib/appointments';
import { NewPractitionerForm } from '../practitioner-forms';

export const metadata: Metadata = { title: 'Register a practitioner' };

const SPECIALTIES: Practitioner['specialty'][] = [
  'GENERAL_PRACTICE',
  'CARDIOLOGY',
  'DERMATOLOGY',
  'PEDIATRICS',
  'PSYCHIATRY',
];

export default function NewPractitioner() {
  return (
    <>
      <h1>Register a practitioner</h1>
      <NewPractitionerForm specialties={SPECIALTIES.map((value) => ({ value, name: specialtyName(value) }))} />
    </>
  );
}
