import Link from 'next/link';
import { AppointmentSlip } from '@/components/appointment-slip';
import button from '@/components/button.module.css';
import { ProblemNote } from '@/components/problem-note';
import { nextAppointment } from '@/lib/appointments';
import { settings } from '@/lib/settings';
import { clinicTimes } from '@/lib/times';

export async function PatientHome({ patientId }: Readonly<{ patientId: string }>) {
  const next = await nextAppointment(patientId);
  if (!next.ok) {
    return <ProblemNote problem={next.problem} />;
  }
  return (
    <>
      <h1>{next.data ? 'Your next appointment' : 'You have no appointment coming up'}</h1>
      {next.data && (
        <AppointmentSlip appointment={next.data} times={clinicTimes(settings().clinicTimeZone)}>
          <Link className={button.quiet} href={`/appointments/${next.data.id}`}>
            Move or cancel
          </Link>
        </AppointmentSlip>
      )}
      <p>
        <Link className={button.main} href="/book">
          Book an appointment
        </Link>
      </p>
    </>
  );
}
