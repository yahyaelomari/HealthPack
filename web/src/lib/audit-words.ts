import type { Speak } from '@/words/speak';

/** Every fact that the services publish, in the order an administrator looks for it. */
export const FACTS = {
  patients: [
    'patient.registered',
    'patient.updated',
    'patient.deactivated',
    'patient.reactivated',
    'patient.died',
    'consent.granted',
    'consent.withdrawn',
  ],
  practitioners: ['practitioner.registered', 'practitioner.contact-changed'],
  appointments: [
    'appointment.booked',
    'appointment.confirmed',
    'appointment.moved',
    'appointment.completed',
    'appointment.cancelled',
  ],
  visits: [
    'encounter.started',
    'encounter.finished',
    'encounter.cancelled',
    'observation.recorded',
    'condition.diagnosed',
    'condition.resolved',
  ],
  laboratory: ['lab-order.placed', 'lab-order.cancelled', 'lab-result.finalized', 'lab-result.critical'],
  prescriptions: ['prescription.issued', 'prescription.dispensed', 'prescription.cancelled'],
  billing: ['invoice.issued', 'invoice.paid', 'invoice.voided', 'claim.submitted', 'claim.answered'],
  documentsAndChat: ['document.stored', 'chat-room.opened', 'chat-room.closed', 'chat-message.sent'],
} as const;

export type Fact = (typeof FACTS)[keyof typeof FACTS][number];

const KNOWN = new Set<string>(Object.values(FACTS).flat());

export const isFact = (type: string): type is Fact => KNOWN.has(type);

/** A fact that is newer than this page keeps its own name. */
export const factInWords = (type: string, t: Speak): string => (isFact(type) ? t(`facts.types.${type}`) : type);
