import type { Metadata } from 'next';
import Link from 'next/link';
import { AppointmentSlip } from '@/components/appointment-slip';
import button from '@/components/button.module.css';
import { ProblemNote } from '@/components/problem-note';
import { appointment, isOpen } from '@/lib/appointments';
import { settings } from '@/lib/settings';
import { clinicTimes } from '@/lib/times';
import { CancelForm } from './cancel-form';

export const metadata: Metadata = { title: 'Appointment' };

const HEADINGS = {
  new: 'Your appointment is booked',
  moved: 'Your appointment is moved',
  cancelled: 'Your appointment is cancelled',
};

export default async function OneAppointment({ params, searchParams }: PageProps<'/appointments/[id]'>) {
  const [{ id }, query] = await Promise.all([params, searchParams]);
  const answer = await appointment(id);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const one = answer.data;
  const happened = (['new', 'moved', 'cancelled'] as const).find((word) => word in query);
  return (
    <>
      <h1>{happened ? HEADINGS[happened] : 'Your appointment'}</h1>
      {happened && <p>We’ll send you a message about it too, the way you asked us to.</p>}
      <AppointmentSlip appointment={one} times={clinicTimes(settings().clinicTimeZone)}>
        {isOpen(one) && (
          <Link className={button.quiet} href={`/appointments/${one.id}/move`}>
            Move to another time
          </Link>
        )}
      </AppointmentSlip>
      {isOpen(one) && <CancelForm id={one.id} />}
      <p>
        <Link href="/appointments">All your appointments</Link>
      </p>
    </>
  );
}
