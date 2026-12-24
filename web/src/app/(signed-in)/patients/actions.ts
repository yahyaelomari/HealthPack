'use server';

import { revalidatePath } from 'next/cache';
import { redirect } from 'next/navigation';
import type { Answer, Problem } from '@/lib/answer';
import { answerTo, patients } from '@/lib/gateway';
import { type PatientValues, requestOf, valuesIn } from '@/lib/patient-form';
import type { PatientSummary } from '@/lib/practice';

/** What the form shows after it was sent. The values come back, so nobody has to type them again. */
export interface Sent {
  values: PatientValues;
  problem?: Problem;
  /** People with the same last name and birth date. */
  alike?: PatientSummary[];
  /** Whom that was asked about. */
  asked?: string;
  saved?: boolean;
}

/** Registers someone, but first shows who has the same last name and birth date: two records of one person are dangerous. */
export async function register(before: Sent | null, form: FormData): Promise<Sent> {
  const values = valuesIn(form);
  const { lastName, birthDate } = values;
  const asked = `${lastName.toLowerCase()} ${birthDate}`;
  if (before?.asked !== asked) {
    const found = await answerTo(patients().GET('/api/v1/patients', { params: { query: { lastName, birthDate, size: 5 } } }));
    if (!found.ok) {
      return { values, problem: found.problem };
    }
    if (found.data.content.length > 0) {
      return { values, asked, alike: found.data.content };
    }
  }
  const answer = await answerTo(patients().POST('/api/v1/patients', { body: requestOf(values) }));
  if (!answer.ok) {
    // Without "asked", so the next try looks again. When only the answer got lost, it finds the record that was made
    return { values, problem: answer.problem };
  }
  redirect(`/patients/${answer.data.id}?new`);
}

/** Changes the details that this person saw. If a colleague was faster, the service refuses. */
export async function change(id: string, version: number, _before: Sent | null, form: FormData): Promise<Sent> {
  const values = valuesIn(form);
  const answer = await answerTo(
    patients().PUT('/api/v1/patients/{id}', {
      params: { path: { id }, header: { 'If-Match': version } },
      body: requestOf(values),
    }),
  );
  if (!answer.ok) {
    return { values, problem: answer.problem };
  }
  revalidatePath('/', 'layout');
  return { values, saved: true };
}

/** Closes a record that nobody uses any more, or opens it again. Nothing in it is lost. */
export async function setActive(id: string, active: boolean): Promise<Problem | null> {
  const params = { params: { path: { id } } };
  const answer = await answerTo(
    active
      ? patients().POST('/api/v1/patients/{id}/reactivate', params)
      : patients().POST('/api/v1/patients/{id}/deactivate', params),
  );
  return after(answer);
}

export interface Recorded {
  recorded: boolean;
  problem: Problem | null;
}

/** The coming appointments are then cancelled by scheduling-service, which hears of it through Kafka. */
export async function recordDeath(id: string, _before: Recorded | null, form: FormData): Promise<Recorded> {
  const dateOfDeath = String(form.get('dateOfDeath'));
  const answer = await answerTo(
    patients().POST('/api/v1/patients/{id}/record-death', { params: { path: { id } }, body: { dateOfDeath } }),
  );
  const problem = after(answer);
  return { recorded: !problem, problem };
}

function after(answer: Answer<unknown>): Problem | null {
  if (!answer.ok) {
    return answer.problem;
  }
  revalidatePath('/', 'layout');
  return null;
}
