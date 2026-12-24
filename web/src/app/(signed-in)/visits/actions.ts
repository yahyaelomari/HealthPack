'use server';

import { revalidatePath } from 'next/cache';
import { redirect } from 'next/navigation';
import type { components as Pharmacy } from '@/api/pharmacy';
import type { Answer, Problem } from '@/lib/answer';
import { appointment } from '@/lib/appointments';
import { answerTo, clinical, lab, pharmacy, scheduling } from '@/lib/gateway';
import { me } from '@/lib/me';
import { visitFor, type VisitType } from '@/lib/visits';

export type Interaction = Pharmacy['schemas']['InteractionResponse'];

/** Either a drug was prescribed, perhaps with warnings, or not, perhaps because of what else the patient takes. */
export type PrescribeAnswer =
  | { prescribed: string; warnings: Interaction[] }
  | { prescribed: null; problem: Problem; interactions: Interaction[] };

const text = (form: FormData, name: string) => String(form.get(name) ?? '').trim();
const now = () => new Date().toISOString();

export async function startVisit(
  of: { appointmentId: string } | { patientId: string },
  form: FormData,
): Promise<Problem | null> {
  const who = await me();
  if (!who.ok) {
    return who.problem;
  }
  let patientId: string;
  let appointmentId: string | undefined;
  if ('appointmentId' in of) {
    appointmentId = of.appointmentId;
    const booked = await appointment(appointmentId);
    if (!booked.ok) {
      return booked.problem;
    }
    patientId = booked.data.patientId;
    const running = await visitFor(appointmentId, patientId);
    if (!running.ok) {
      return running.problem;
    }
    if (running.data) {
      return redirect(`/visits/${running.data.id}`);
    }
  } else {
    patientId = of.patientId;
  }
  const { practitionerId } = who.data;
  if (!practitionerId) {
    return { status: 403, detail: 'Only a practitioner can start a visit.', correlationId: null };
  }
  const started = await answerTo(
    clinical().POST('/api/v1/encounters', {
      body: {
        patientId,
        practitionerId,
        ...(appointmentId && { appointmentId }),
        type: text(form, 'type') as VisitType,
        startedAt: now(),
        ...(text(form, 'reason') && { reason: text(form, 'reason') }),
      },
    }),
  );
  if (started.ok) {
    return redirect(`/visits/${started.data.id}`);
  }
  if (started.problem.status === 409 && appointmentId) {
    // A second click, or a colleague, was a moment faster: go to that visit
    const faster = await visitFor(appointmentId, patientId);
    if (faster.ok && faster.data) {
      return redirect(`/visits/${faster.data.id}`);
    }
  }
  return started.problem;
}

export async function measure(encounterId: string, form: FormData): Promise<Problem | null> {
  return shownAgain(
    await answerTo(
      clinical().POST('/api/v1/encounters/{encounterId}/observations', {
        params: { path: { encounterId } },
        body: { code: text(form, 'code'), value: Number(form.get('value')), unit: text(form, 'unit'), recordedAt: now() },
      }),
    ),
  );
}

export async function diagnose(encounterId: string, form: FormData): Promise<Problem | null> {
  const onsetDate = text(form, 'onsetDate');
  return shownAgain(
    await answerTo(
      clinical().POST('/api/v1/encounters/{encounterId}/conditions', {
        params: { path: { encounterId } },
        body: { code: text(form, 'code'), ...(onsetDate && { onsetDate }), recordedAt: now() },
      }),
    ),
  );
}

export async function resolve(conditionId: string): Promise<Problem | null> {
  return shownAgain(
    await answerTo(clinical().POST('/api/v1/conditions/{id}/resolve', { params: { path: { id: conditionId } } })),
  );
}

export async function orderTest(encounterId: string, form: FormData): Promise<Problem | null> {
  const priority = text(form, 'priority') as 'ROUTINE' | 'URGENT' | 'STAT';
  return shownAgain(
    await answerTo(lab().POST('/api/v1/lab-orders', { body: { encounterId, code: text(form, 'code'), priority } })),
  );
}

export async function cancelTest(id: string, form: FormData): Promise<Problem | null> {
  return shownAgain(
    await answerTo(
      lab().POST('/api/v1/lab-orders/{id}/cancel', { params: { path: { id } }, body: { reason: text(form, 'reason') } }),
    ),
  );
}

export async function prescribe(encounterId: string, form: FormData): Promise<PrescribeAnswer> {
  let interactions: Interaction[] = [];
  const overrideDrugs = form.getAll('overrideDrugs').map(String);
  const answer = await answerTo(
    pharmacy()
      .POST('/api/v1/prescriptions', {
        body: {
          encounterId,
          code: text(form, 'code'),
          dosage: text(form, 'dosage'),
          quantity: Number(form.get('quantity')),
          daysSupply: Number(form.get('daysSupply')),
          refills: Number(form.get('refills')),
          overrideReason: text(form, 'overrideReason') || null,
          ...(overrideDrugs.length > 0 && { overrideDrugs }),
        },
      })
      .then((reply) => {
        interactions = interactionsIn(reply.error);
        return reply;
      }),
  );
  if (!answer.ok) {
    return { prescribed: null, problem: answer.problem, interactions };
  }
  revalidatePath('/visits', 'layout');
  return { prescribed: answer.data.display, warnings: answer.data.warnings };
}

/** pharmacy-service puts what it found beside the usual fields of a refusal. */
function interactionsIn(refusal: unknown): Interaction[] {
  if (typeof refusal !== 'object' || refusal === null || !('interactions' in refusal)) {
    return [];
  }
  return Array.isArray(refusal.interactions) ? (refusal.interactions as Interaction[]) : [];
}

export async function cancelPrescription(id: string, form: FormData): Promise<Problem | null> {
  return shownAgain(
    await answerTo(
      pharmacy().POST('/api/v1/prescriptions/{id}/cancel', {
        params: { path: { id } },
        body: { reason: text(form, 'reason') },
      }),
    ),
  );
}

export async function finishVisit(id: string): Promise<Problem | null> {
  const finished = await answerTo(
    clinical().POST('/api/v1/encounters/{id}/finish', { params: { path: { id } }, body: { endedAt: now() } }),
  );
  if (!finished.ok) {
    return finished.problem;
  }
  const { appointmentId } = finished.data;
  if (appointmentId) {
    // The visit is what counts. If this fails, the day's list still offers "Mark as done"
    await answerTo(scheduling().POST('/api/v1/appointments/{id}/complete', { params: { path: { id: appointmentId } } }));
  }
  return redirect('/today');
}

export async function cancelVisit(id: string, form: FormData): Promise<Problem | null> {
  return shownAgain(
    await answerTo(
      clinical().POST('/api/v1/encounters/{id}/cancel', {
        params: { path: { id } },
        body: { reason: text(form, 'reason') },
      }),
    ),
  );
}

/** The page loads the visit again, so it shows what the service saved. */
function shownAgain(answer: Answer<unknown>): Problem | null {
  // Also after an outage: what was sent may have been saved, and only the answer got lost. Whoever sees it there doesn't
  // send it a second time
  if (answer.ok || answer.problem.status >= 500) {
    revalidatePath('/visits', 'layout');
  }
  return answer.ok ? null : answer.problem;
}
