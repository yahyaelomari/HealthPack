import type { Metadata } from 'next';
import Link from 'next/link';
import { ProblemNote } from '@/components/problem-note';
import { answerTo, patients } from '@/lib/gateway';
import { valuesOf } from '@/lib/patient-form';
import { LinkLogin } from '../../link-login';
import { PatientDetailsForm } from '../patient-form';
import { CloseRecord } from './close-record';

export const metadata: Metadata = { title: 'Patient' };

/** Who a patient is and how to reach them. What is medical isn't here: an administrator doesn't see it. */
export default async function PatientDetails({ params, searchParams }: PageProps<'/patients/[id]'>) {
  const [{ id }, query] = await Promise.all([params, searchParams]);
  const answer = await answerTo(patients().GET('/api/v1/patients/{id}', { params: { path: { id } } }));
  if (!answer.ok) {
    return (
      <>
        <h1>Patient</h1>
        <ProblemNote problem={answer.problem} />
      </>
    );
  }
  const patient = answer.data;
  return (
    <>
      <h1>{patient.fullName}</h1>
      <p>
        {query.new !== undefined && 'Registered. '}Record {patient.mrn}
        {patient.status !== 'ACTIVE' && `, ${patient.status.toLowerCase()}`}.{' '}
        <Link href={`/audit?patient=${id}`}>What happened</Link>
      </p>
      <PatientDetailsForm id={id} version={patient.version} values={valuesOf(patient)} />
      <LinkLogin type="PATIENT" targetId={id} />
      {(patient.status === 'ACTIVE' || patient.status === 'INACTIVE') && (
        <CloseRecord id={id} active={patient.status === 'ACTIVE'} />
      )}
    </>
  );
}
