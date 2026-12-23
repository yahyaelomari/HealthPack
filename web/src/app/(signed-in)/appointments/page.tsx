import type { Metadata } from 'next';
import Link from 'next/link';
import { AppointmentSlip } from '@/components/appointment-slip';
import button from '@/components/button.module.css';
import { NotLinked } from '@/components/not-linked';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import { appointmentsOf, isOpen } from '@/lib/appointments';
import { me } from '@/lib/me';
import { pageNumber } from '@/lib/pages';
import { settings } from '@/lib/settings';
import { clinicTimes } from '@/lib/times';

export const metadata: Metadata = { title: 'Your appointments' };

export default async function Appointments({ searchParams }: PageProps<'/appointments'>) {
  const [who, { page }] = await Promise.all([me(), searchParams]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  if (!who.data.patientId) {
    return <NotLinked roles={who.data.roles} />;
  }
  const answer = await appointmentsOf(who.data.patientId, pageNumber(page));
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { appointments, page: shown, totalPages } = answer.data;
  const times = clinicTimes(settings().clinicTimeZone);
  return (
    <>
      <h1>Your appointments</h1>
      {appointments.length === 0 && (
        <p>
          You have no appointments yet. <Link href="/book">Book your first one</Link>.
        </p>
      )}
      {appointments.map((one) => (
        <AppointmentSlip key={one.id} appointment={one} times={times}>
          {isOpen(one) && (
            <Link className={button.quiet} href={`/appointments/${one.id}`}>
              Move or cancel
            </Link>
          )}
        </AppointmentSlip>
      ))}
      <Pager page={shown} totalPages={totalPages} hrefFor={(number) => `/appointments?page=${number}`} />
    </>
  );
}
