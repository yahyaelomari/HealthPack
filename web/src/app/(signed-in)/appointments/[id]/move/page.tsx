import type { Metadata } from 'next';
import Link from 'next/link';
import { ProblemNote } from '@/components/problem-note';
import { WeekPicker } from '@/components/week-picker';
import { appointment, isOpen, practitioner } from '@/lib/appointments';
import { settings } from '@/lib/settings';
import { clinicTimes } from '@/lib/times';
import { move } from '../../actions';

export const metadata: Metadata = { title: 'Move an appointment' };

export default async function Move({ params, searchParams }: PageProps<'/appointments/[id]/move'>) {
  const [{ id }, { from }] = await Promise.all([params, searchParams]);
  const answer = await appointment(id);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const one = answer.data;
  if (!isOpen(one)) {
    return (
      <p>
        This appointment can’t be moved any more. <Link href="/book">Book a new one</Link>.
      </p>
    );
  }
  const who = await practitioner(one.practitionerId);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const times = clinicTimes(settings().clinicTimeZone);
  return (
    <>
      <h1>Move your appointment</h1>
      <p>
        It is on {times.day(one.slotStart)} at {times.time(one.slotStart)} with {who.data.fullName}. It stays there
        until you confirm a new time. <Link href={`/appointments/${id}`}>Keep it as it is</Link>
      </p>
      <WeekPicker
        practitioner={who.data}
        from={from}
        times={times}
        hrefFor={(day) => `/appointments/${id}/move?from=${day}`}
        finish={move.bind(null, id, one.version)}
        finishLabel="Move it here"
        asksForReason={false}
      />
    </>
  );
}
