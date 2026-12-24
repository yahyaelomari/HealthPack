import type { ReactNode } from 'react';
import type { Listed } from '@/lib/appointments';
import type { ClinicTimes } from '@/lib/times';
import styles from './appointment-slip.module.css';

const STATUS: Record<Listed['status'], string> = {
  REQUESTED: 'Waiting for the clinic to confirm',
  CONFIRMED: 'Confirmed',
  CANCELLED: 'Cancelled',
  COMPLETED: 'Done',
};

/** One appointment, laid out like the card a reception desk hands over. */
export function AppointmentSlip({
  appointment,
  times,
  children,
}: Readonly<{ appointment: Listed; times: ClinicTimes; children?: ReactNode }>) {
  const { slotStart, slotEnd, status, practitionerName, reason, cancelReason } = appointment;
  return (
    <article className={styles.slip} data-status={status.toLowerCase()}>
      <p className={styles.time}>
        <time dateTime={slotStart}>{times.time(slotStart)}</time>
        <span>until {times.time(slotEnd)}</span>
      </p>
      <div className={styles.body}>
        <h3>{times.day(slotStart)}</h3>
        <p>{practitionerName ?? 'The name can’t be shown right now'}</p>
        {reason && <p className={styles.reason}>{reason}</p>}
        <p className={styles.status}>
          {STATUS[status]}
          {cancelReason && `: ${cancelReason}`}
        </p>
        {children && <div className={styles.actions}>{children}</div>}
      </div>
    </article>
  );
}
