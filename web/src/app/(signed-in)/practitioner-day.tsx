import Link from 'next/link';
import button from '@/components/button.module.css';
import { ProblemNote } from '@/components/problem-note';
import table from '@/components/table.module.css';
import { dayOf, type Visit } from '@/lib/practice';
import { settings } from '@/lib/settings';
import { type ClinicTimes, clinicTimes, parseDay, plusDays, shortDay } from '@/lib/times';
import styles from './practitioner-day.module.css';
import { VisitAction } from './visit-actions';
import type { Step } from './visit-steps';

const STATUS: Record<Visit['status'], string> = {
  REQUESTED: 'To confirm',
  CONFIRMED: 'Confirmed',
  CANCELLED: 'Cancelled',
  COMPLETED: 'Done',
};

export async function PractitionerDay({ practitionerId, day }: Readonly<{ practitionerId: string; day: unknown }>) {
  const times = clinicTimes(settings().clinicTimeZone);
  const today = times.isoDay(new Date());
  const shown = parseDay(day) ?? today;
  const visits = await dayOf(practitionerId, shown);
  return (
    <>
      <h1>{shown === today ? 'Today' : shortDay(shown)}</h1>
      <nav className={styles.days} aria-label="Days">
        <Link className={button.quiet} href={`/today?day=${plusDays(shown, -1)}`}>
          Day before
        </Link>
        {shown !== today && (
          <Link className={button.quiet} href="/today">
            Today
          </Link>
        )}
        <Link className={button.quiet} href={`/today?day=${plusDays(shown, 1)}`}>
          Day after
        </Link>
      </nav>
      {!visits.ok && <ProblemNote problem={visits.problem} />}
      {visits.ok && visits.data.length === 0 && <p>No appointments on this day.</p>}
      {visits.ok && visits.data.length > 0 && (
        <div className={table.scroll}>
          <table className={`${table.table} ${styles.visits}`}>
            <thead>
              <tr>
                <th scope="col">Time</th>
                <th scope="col">Patient</th>
                <th scope="col">Reason</th>
                <th scope="col">Status</th>
                <th scope="col">Next step</th>
              </tr>
            </thead>
            <tbody>
              {visits.data.map((visit) => (
                <tr key={visit.id} data-status={visit.status.toLowerCase()}>
                  <td>
                    <time dateTime={visit.slotStart}>{times.time(visit.slotStart)}</time>
                  </td>
                  <td>{visit.patientName ?? 'The name can’t be shown right now'}</td>
                  <td>{visit.reason}</td>
                  <td>
                    {STATUS[visit.status]}
                    {visit.cancelReason && `: ${visit.cancelReason}`}
                  </td>
                  <td>{actionFor(visit, times)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </>
  );
}

function actionFor(visit: Visit, times: ClinicTimes) {
  const step = nextStep(visit);
  const about = `${times.time(visit.slotStart)}, ${visit.patientName ?? 'name unknown'}`;
  return (
    <div className={styles.steps}>
      {step === 'complete' && (
        <Link className={button.main} href={`/visits/new?appointment=${visit.id}`} aria-label={`Visit: ${about}`}>
          Visit
        </Link>
      )}
      {step && <VisitAction id={visit.id} step={step} about={about} />}
    </div>
  );
}

/** A requested appointment waits for a yes, and a confirmed one can be done once it has begun. */
function nextStep({ status, slotStart }: Visit): Step | null {
  if (status === 'REQUESTED') {
    return 'confirm';
  }
  return status === 'CONFIRMED' && Date.parse(slotStart) <= Date.now() ? 'complete' : null;
}
