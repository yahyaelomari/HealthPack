import { redirect } from 'next/navigation';
import type { ReactNode } from 'react';
import { PageHead } from '@/components/page-head';
import { ProblemNote } from '@/components/problem-note';
import { NameStar, toneOf } from '@/components/star';
import { appointment } from '@/lib/appointments';
import { clock } from '@/lib/clock';
import { recordOf } from '@/lib/record';
import { ageOn } from '@/lib/times';
import { visitFor } from '@/lib/visits';
import { allWords, titled } from '@/lib/words';
import { StartVisit } from './start-visit';

export const generateMetadata = () => titled('visitNew');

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
  const [t, times, record] = await Promise.all([allWords(), clock(), recordOf(patientId)]);
  // Without the record a visit can still begin
  const patient = record.ok ? record.data : null;
  const name = patient && `${patient.firstName} ${patient.lastName}`;
  const happenings = patient?.timeline.ok ? patient.timeline.data : [];
  const before = happenings.find(({ kind, status }) => kind === 'VISIT' && status !== 'CANCELLED');
  const about = [
    patient?.birthDate && t('age.years', { years: ageOn(times.isoDay(new Date()), patient.birthDate) }),
    before && t('doctor.start.last', { date: times.day(before.happenedAt) }),
  ].filter(Boolean);
  return (
    <>
      <PageHead
        back={{ href: `/records/${patientId}`, label: t('doctor.record.back') }}
        lead={name && <NameStar name={name} tone={toneOf(patientId)} size={104} />}
        title={
          name
            ? t.rich('doctor.start.title', { name, who: (chunks: ReactNode) => <bdi>{chunks}</bdi> })
            : t('doctor.start.unnamed')
        }
        about={about.length > 0 && about.join('. ')}
      />
      <StartVisit of={of} reason={reason} />
    </>
  );
}
