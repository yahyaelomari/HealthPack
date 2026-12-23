import type { Metadata } from 'next';
import { NewPatientForm } from '../patient-form';

export const metadata: Metadata = { title: 'Register a patient' };

export default function NewPatient() {
  return (
    <>
      <h1>Register a patient</h1>
      <NewPatientForm />
    </>
  );
}
