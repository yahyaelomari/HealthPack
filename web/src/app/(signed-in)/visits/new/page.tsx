import type { Metadata } from 'next';
import { redirect } from 'next/navigation';
import { ProblemNote } from '@/components/problem-note';
import { appointment } from '@/lib/appointments';
import { patientNames } from '@/lib/practice';
import { visitFor } from '@/lib/visits';
import { StartVisit } from './start-visit';

export const metadata: Metadata = { title: 'Start a visit' };

/** `?appointment=` for somebody who booked, `?patient=` for somebody who just came. */
export default async function NewVisit({ searchParams }: PageProps<'/visits/new'>) {
  const { appointment: booked, patient } = await searchParams;
  if (typeof booked === 'string') {
    const answer = await appointment(booked);
    if (!answer.ok) {
      return <ProblemNote problem={answer.problem} />;
    }
    const { patientId, reason } = answer.data;
    const running = await visitFor(booked, patientId);
    if (running.ok && running.data) {
      redirect(`/visits/${running.data.id}`);
    }
    return <Start of={{ appointmentId: booked }} patientId={patientId} reason={reason} />;
  }
  return typeof patient === 'string' ? (
    <Start of={{ patientId: patient }} patientId={patient} reason={null} />
  ) : (
    redirect('/today')
  );
}

async function Start({
  of,
  patientId,
  reason,
}: Readonly<{ of: { appointmentId: string } | { patientId: string }; patientId: string; reason: string | null }>) {
  const names = await patientNames([patientId]);
  return (
    <>
      <h1>Visit of {names.get(patientId) ?? 'a patient whose name can’t be shown right now'}</h1>
      <StartVisit of={of} reason={reason} />
    </>
  );
}
