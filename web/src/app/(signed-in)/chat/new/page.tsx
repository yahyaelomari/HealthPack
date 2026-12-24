import type { Metadata } from 'next';
import { NotLinked } from '@/components/not-linked';
import { ProblemNote } from '@/components/problem-note';
import { appointmentsOf } from '@/lib/appointments';
import { me } from '@/lib/me';
import { FindSomeone } from '../find-someone';
import { WriteTo } from '../chat-buttons';
import styles from '../chat.module.css';

export const metadata: Metadata = { title: 'Write to someone' };

/**
 * A practitioner can write to every patient of the clinic, and a patient to those they have an appointment with.
 * Somebody can be both.
 */
export default async function NewChat() {
  const who = await me();
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const { patientId, practitionerId, roles } = who.data;
  if (!patientId && !practitionerId) {
    return <NotLinked roles={roles} />;
  }
  return (
    <>
      {practitionerId && <FindSomeone />}
      {patientId && <MyPractitioners patientId={patientId} />}
    </>
  );
}

async function MyPractitioners({ patientId }: Readonly<{ patientId: string }>) {
  const answer = await appointmentsOf(patientId, 0);
  const names = new Map(
    answer.ok ? answer.data.appointments.map((one) => [one.practitionerId, one.practitionerName ?? 'Your practitioner']) : [],
  );
  return (
    <>
      <h1>Who would you like to write to?</h1>
      {!answer.ok && <ProblemNote problem={answer.problem} />}
      {answer.ok && names.size === 0 && <p>Once you have an appointment, you can write to that practitioner here.</p>}
      {names.size > 0 && (
        <ul className={styles.rooms}>
          {[...names].map(([practitionerId, name]) => (
            <li key={practitionerId}>
              <strong>{name}</strong>
              <WriteTo whom={{ practitionerId }} label="Write" about={`Write to ${name}`} />
            </li>
          ))}
        </ul>
      )}
    </>
  );
}
