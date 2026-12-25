import 'server-only';
import { ask, graphql } from '@/lib/bff';
import { isCritical } from '@/lib/lab-words';

// A small part of the question for the whole record, under the same name, because the preview knows questions by name
const GLANCE = graphql(`
  query Record($id: ID!) {
    patient(id: $id) {
      firstName
      prescriptions {
        supplyUntil
      }
      labValues {
        labOrderId
        flag
        measuredAt
      }
    }
  }
`);

export interface Glance {
  firstName: string | null;
  /** How many drugs wait at the pharmacy. */
  toPickUp: number;
  /** The report with a dangerous value that is still new, and that no newer one has replaced. */
  dangerous: { report: string; measuredAt: string } | null;
}

/** How long the start page speaks of it. That is a choice, not a medical rule, and the report stays among the results. */
const URGENT_FOR = 14 * 24 * 60 * 60 * 1000;

/** What the start page says besides the next appointment. Whatever can't be read is left out: each has its own page. */
export async function glanceAt(patientId: string): Promise<Glance> {
  const answer = await ask(GLANCE, { id: patientId });
  const patient = answer.ok ? answer.data.data.patient : null;
  const dangerous = patient?.labValues?.find(
    ({ flag, measuredAt }) => isCritical(flag) && Date.now() - Date.parse(measuredAt) < URGENT_FOR,
  );
  return {
    firstName: patient?.firstName ?? null,
    toPickUp: patient?.prescriptions?.filter(({ supplyUntil }) => supplyUntil === null).length ?? 0,
    dangerous: dangerous ? { report: dangerous.labOrderId, measuredAt: dangerous.measuredAt } : null,
  };
}
