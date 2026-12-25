import type { Fact, World } from './world';

/** What the audit log calls each thing that somebody can do. */
const TYPES: Record<string, string> = {
  'POST /api/v1/patients': 'patient.registered',
  'PUT /api/v1/patients/{id}': 'patient.updated',
  'POST /api/v1/patients/{id}/deactivate': 'patient.deactivated',
  'POST /api/v1/patients/{id}/reactivate': 'patient.reactivated',
  'POST /api/v1/patients/{id}/record-death': 'patient.died',
  'PUT /api/v1/consents/{scope}': 'consent.granted',
  'DELETE /api/v1/consents/{scope}': 'consent.withdrawn',
  'POST /api/v1/practitioners': 'practitioner.registered',
  'PUT /api/v1/practitioners/{id}/contact': 'practitioner.contact-changed',
  'POST /api/v1/appointments': 'appointment.booked',
  'POST /api/v1/appointments/{id}/confirm': 'appointment.confirmed',
  'PUT /api/v1/appointments/{id}/reschedule': 'appointment.moved',
  'POST /api/v1/appointments/{id}/complete': 'appointment.completed',
  'POST /api/v1/appointments/{id}/cancel': 'appointment.cancelled',
  'POST /api/v1/encounters': 'encounter.started',
  'POST /api/v1/encounters/{id}/finish': 'encounter.finished',
  'POST /api/v1/encounters/{id}/cancel': 'encounter.cancelled',
  'POST /api/v1/encounters/{encounterId}/observations': 'observation.recorded',
  'POST /api/v1/encounters/{encounterId}/conditions': 'condition.diagnosed',
  'POST /api/v1/conditions/{id}/resolve': 'condition.resolved',
  'POST /api/v1/lab-orders': 'lab-order.placed',
  'POST /api/v1/lab-orders/{id}/cancel': 'lab-order.cancelled',
  'POST /api/v1/prescriptions': 'prescription.issued',
  'POST /api/v1/prescriptions/{id}/dispense': 'prescription.dispensed',
  'POST /api/v1/prescriptions/{id}/cancel': 'prescription.cancelled',
  'POST /api/v1/invoices/{id}/issue': 'invoice.issued',
  'POST /api/v1/invoices/{id}/void': 'invoice.voided',
  'POST /api/v1/invoices/{id}/claims': 'claim.submitted',
  'POST /api/v1/claims/{id}/answer': 'claim.answered',
  'POST /api/v1/chat/rooms': 'chat-room.opened',
  'POST /api/v1/chat/rooms/{id}/close': 'chat-room.closed',
  'POST /api/v1/chat/rooms/{id}/messages': 'chat-message.sent',
};

/** What an answer says about itself, as far as it does. */
interface Said {
  id?: string;
  patientId?: string;
  encounterId?: string;
  invoiceId?: string;
  prescriptionId?: string;
  roomId?: string;
}

/** Notes what somebody did, as every service does it through its outbox. */
export function note(world: World, did: string, at: string, actor: { subject: string; patientId: string | null }, answer: unknown): void {
  const type = TYPES[did];
  if (type) {
    const said = (answer ?? {}) as Said;
    const patientId = type.startsWith('patient.') ? (said.id ?? null) : (patientOf(world, said) ?? actor.patientId);
    world.facts.push({ at, type, subject: said.prescriptionId ?? said.id ?? actor.subject, patientId, actor: actor.subject });
  }
}

function patientOf(world: World, said: Said): string | undefined {
  if (said.patientId) {
    return said.patientId;
  }
  const belongs: [string | undefined, { id: string; patientId: string }[]][] = [
    [said.encounterId, world.encounters],
    [said.invoiceId, world.invoices],
    [said.prescriptionId, world.prescriptions],
    [said.roomId, world.rooms],
  ];
  for (const [id, list] of belongs) {
    const one = id && list.find((each) => each.id === id);
    if (one) {
      return one.patientId;
    }
  }
  return undefined;
}

/** The year before the visitor came. Only what has a date of its own. */
export function seedFacts(world: World): Fact[] {
  const doctor = 'aaaaaaaa-0000-4000-8000-000000000002';
  const fact = (type: string, at: string, subject: string, patientId: string | null, actor: string | null = doctor): Fact => ({
    type,
    at,
    subject,
    patientId,
    actor,
  });
  const visitOf = (id: string) => world.encounters.find((one) => one.id === id)?.patientId ?? null;
  const facts = [
    ...world.patients.map((one) => fact('patient.registered', one.createdAt, one.id, one.id, null)),
    ...world.practitioners.map((one) => fact('practitioner.registered', one.createdAt, one.id, null, null)),
    ...world.encounters.flatMap((one) => [
      fact('encounter.started', one.startedAt, one.id, one.patientId),
      ...(one.endedAt ? [fact('encounter.finished', one.endedAt, one.id, one.patientId)] : []),
    ]),
    ...world.observations.map((one) => fact('observation.recorded', one.recordedAt, one.id, visitOf(one.encounterId))),
    ...world.conditions.map((one) => fact('condition.diagnosed', one.recordedAt, one.id, visitOf(one.encounterId))),
    ...world.labOrders.flatMap((one) => {
      const results = world.labResults.filter(({ labOrderId }) => labOrderId === one.id);
      const [first] = results;
      return [
        fact('lab-order.placed', one.orderedAt, one.id, one.patientId),
        ...(first ? [fact('lab-result.finalized', first.measuredAt, one.id, one.patientId, null)] : []),
        ...(first && results.some(({ flag }) => flag?.startsWith('CRITICAL'))
          ? [fact('lab-result.critical', first.measuredAt, one.id, one.patientId, null)]
          : []),
      ];
    }),
    ...world.prescriptions.map((one) => fact('prescription.issued', one.issuedAt, one.id, one.patientId)),
  ];
  return facts.toSorted((a, b) => a.at.localeCompare(b.at));
}
