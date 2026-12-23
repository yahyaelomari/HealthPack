'use server';

import { revalidatePath } from 'next/cache';
import { redirect } from 'next/navigation';
import type { components } from '@/api/scheduling';
import type { Problem } from '@/lib/answer';
import { answerTo, scheduling } from '@/lib/gateway';

type Schemas = components['schemas'];
export type WorkingHours = Schemas['WorkingHours'];

/** What a form shows after it was sent. The values come back, so nobody has to type them again. */
export interface Sent {
  values: Record<string, string>;
  problem?: Problem;
  saved?: boolean;
}

export async function register(_before: Sent | null, form: FormData): Promise<Sent> {
  const values = textIn(form, ['fullName', 'npi', 'specialty']);
  const answer = await answerTo(
    scheduling().POST('/api/v1/practitioners', { body: values as Schemas['RegisterPractitionerRequest'] }),
  );
  if (!answer.ok) {
    return { values, problem: answer.problem };
  }
  revalidatePath('/practitioners');
  redirect(`/practitioners/${answer.data.id}?new`);
}

export async function saveContact(id: string, _before: Sent | null, form: FormData): Promise<Sent> {
  const values = textIn(form, ['email', 'phone']);
  const answer = await answerTo(
    scheduling().PUT('/api/v1/practitioners/{id}/contact', {
      params: { path: { id } },
      body: { email: values.email, phone: values.phone === '' ? null : values.phone },
    }),
  );
  return answer.ok ? { values, saved: true } : { values, problem: answer.problem };
}

/** Replaces the whole week. Null means it is saved. */
export async function saveHours(practitionerId: string, hours: WorkingHours[]): Promise<Problem | null> {
  const answer = await answerTo(
    scheduling().PUT('/api/v1/practitioners/{practitionerId}/availability', {
      params: { path: { practitionerId } },
      body: { hours },
    }),
  );
  if (!answer.ok) {
    return answer.problem;
  }
  revalidatePath(`/practitioners/${practitionerId}`);
  return null;
}

function textIn<Name extends string>(form: FormData, names: Name[]): Record<Name, string> {
  return Object.fromEntries(names.map((name) => [name, String(form.get(name) ?? '').trim()])) as Record<Name, string>;
}
