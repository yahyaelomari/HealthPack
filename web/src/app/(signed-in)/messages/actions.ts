'use server';

import { revalidatePath } from 'next/cache';
import type { Answer, Problem } from '@/lib/answer';
import { answerTo, notifications } from '@/lib/gateway';
import { me } from '@/lib/me';

/** What a browser's PushSubscription.toJSON() holds, as far as the service needs it. */
export interface BrowserAddress {
  endpoint: string;
  keys: { p256dh: string; auth: string };
}

const NOT_LINKED: Problem = { status: 403, detail: 'This login is not linked to a patient.', correlationId: null };

export type Saved = { saved: true } | { saved: false; problem: Problem };

export async function savePreferences(_before: Saved | null, form: FormData): Promise<Saved> {
  const patientId = await whoseMessages();
  if (!patientId.ok) {
    return { saved: false, problem: patientId.problem };
  }
  const quiet = form.get('quiet') === 'on';
  const answer = await answerTo(
    notifications().PUT('/api/v1/notifications/preferences/{patientId}', {
      params: { path: { patientId: patientId.data } },
      body: {
        emailEnabled: form.get('email') === 'on',
        smsEnabled: form.get('sms') === 'on',
        timeZone: String(form.get('timeZone')),
        ...(quiet && { quietStart: String(form.get('quietStart')), quietEnd: String(form.get('quietEnd')) }),
      },
    }),
  );
  if (!answer.ok) {
    return { saved: false, problem: answer.problem };
  }
  revalidatePath('/messages');
  return { saved: true };
}

/** The key a browser needs before it can subscribe. A 404 means that messages in browsers are off here. */
export async function pushKey(): Promise<Answer<string>> {
  const answer = await answerTo(notifications().GET('/api/v1/push-subscriptions/key'));
  return answer.ok ? { ok: true, data: answer.data.publicKey } : answer;
}

/** Safe to repeat: the service knows a browser by its address, and gives it the same ID again. */
export async function rememberBrowser(address: BrowserAddress): Promise<Answer<string>> {
  const patientId = await whoseMessages();
  if (!patientId.ok) {
    return patientId;
  }
  const { endpoint, keys } = address;
  const answer = await answerTo(
    notifications().POST('/api/v1/push-subscriptions', {
      body: { patientId: patientId.data, endpoint, keys: { p256dh: keys.p256dh, auth: keys.auth } },
    }),
  );
  return answer.ok ? { ok: true, data: answer.data.id } : answer;
}

export async function forgetBrowser(address: BrowserAddress): Promise<Problem | null> {
  const id = await rememberBrowser(address);
  if (!id.ok) {
    return id.problem;
  }
  const answer = await answerTo(
    notifications().DELETE('/api/v1/push-subscriptions/{id}', { params: { path: { id: id.data } } }),
  );
  return answer.ok ? null : answer.problem;
}

async function whoseMessages(): Promise<Answer<string>> {
  const who = await me();
  if (!who.ok) {
    return who;
  }
  return who.data.patientId ? { ok: true, data: who.data.patientId } : { ok: false, problem: NOT_LINKED };
}
