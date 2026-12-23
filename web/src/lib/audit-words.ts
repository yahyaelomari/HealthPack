/** Every fact that the services publish, in the order an administrator looks for it. */
export const FACTS: Record<string, Record<string, string>> = {
  Patients: {
    'patient.registered': 'Patient registered',
    'patient.updated': 'Patient’s details changed',
    'patient.deactivated': 'Patient deactivated',
    'patient.reactivated': 'Patient reactivated',
    'patient.died': 'Death recorded',
    'consent.granted': 'Consent given',
    'consent.withdrawn': 'Consent withdrawn',
  },
  Practitioners: {
    'practitioner.registered': 'Practitioner registered',
    'practitioner.contact-changed': 'Practitioner’s contact changed',
  },
  Appointments: {
    'appointment.booked': 'Appointment booked',
    'appointment.confirmed': 'Appointment confirmed',
    'appointment.moved': 'Appointment moved',
    'appointment.completed': 'Appointment completed',
    'appointment.cancelled': 'Appointment cancelled',
  },
  Visits: {
    'encounter.started': 'Visit started',
    'encounter.finished': 'Visit finished',
    'encounter.cancelled': 'Visit cancelled',
    'observation.recorded': 'Measurement recorded',
    'condition.diagnosed': 'Diagnosis made',
    'condition.resolved': 'Diagnosis resolved',
  },
  Laboratory: {
    'lab-order.placed': 'Lab test ordered',
    'lab-order.cancelled': 'Lab test cancelled',
    'lab-result.finalized': 'Lab results received',
    'lab-result.critical': 'Dangerous lab value reported',
  },
  Prescriptions: {
    'prescription.issued': 'Drug prescribed',
    'prescription.dispensed': 'Drug handed out',
    'prescription.cancelled': 'Prescription cancelled',
  },
  Billing: {
    'invoice.issued': 'Invoice issued',
    'invoice.paid': 'Invoice paid',
    'invoice.voided': 'Invoice made void',
    'claim.submitted': 'Claim sent to the insurance',
    'claim.answered': 'Claim answered by the insurance',
  },
  'Documents and chat': {
    'document.stored': 'Document stored',
    'chat-room.opened': 'Chat opened',
    'chat-room.closed': 'Chat closed',
    'chat-message.sent': 'Chat message sent',
  },
};

const WORDS = new Map(Object.values(FACTS).flatMap((facts) => Object.entries(facts)));

export const isFact = (type: string): boolean => WORDS.has(type);

/** A fact that is newer than this page keeps its own name. */
export const factInWords = (type: string): string => WORDS.get(type) ?? type;
