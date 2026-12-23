import type { Metadata } from 'next';
import Link from 'next/link';
import { ProblemNote } from '@/components/problem-note';
import { WeekPicker } from '@/components/week-picker';
import { practitioner, practitioners, specialtyName } from '@/lib/appointments';
import { settings } from '@/lib/settings';
import { clinicTimes } from '@/lib/times';
import { book } from './actions';
import styles from './page.module.css';

export const metadata: Metadata = { title: 'Book an appointment' };

export default async function Book({ searchParams }: PageProps<'/book'>) {
  const { practitioner: id, from } = await searchParams;
  return (
    <>
      <h1>Book an appointment</h1>
      {typeof id === 'string' ? <PickTime id={id} from={from} /> : <PickPractitioner />}
    </>
  );
}

async function PickPractitioner() {
  const answer = await practitioners();
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  if (answer.data.length === 0) {
    return <p>Nobody takes appointments online yet. Please call the clinic.</p>;
  }
  return (
    <section className={styles.who}>
      <h2>Who would you like to see?</h2>
      <ul>
        {answer.data.map(({ id, fullName, specialty }) => (
          <li key={id}>
            <Link href={`/book?practitioner=${id}`}>
              <strong>{fullName}</strong>
              <span>{specialtyName(specialty)}</span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  );
}

async function PickTime({ id, from }: Readonly<{ id: string; from: unknown }>) {
  const who = await practitioner(id);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  return (
    <>
      <p>
        {who.data.fullName}, {specialtyName(who.data.specialty).toLowerCase()}.{' '}
        <Link href="/book">See someone else</Link>
      </p>
      <WeekPicker
        practitioner={who.data}
        from={from}
        times={clinicTimes(settings().clinicTimeZone)}
        hrefFor={(day) => `/book?practitioner=${id}&from=${day}`}
        finish={book}
        finishLabel="Book this time"
        asksForReason
      />
    </>
  );
}
