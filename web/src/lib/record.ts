import 'server-only';
import type { ResultOf } from 'gql.tada';
import type { Answer, Problem } from './answer';
import { ask, graphql } from './bff';

const RECORD = graphql(`
  query Record($id: ID!) {
    patient(id: $id) {
      id
      mrn
      firstName
      lastName
      birthDate
      deceasedOn
      closed
      upcomingAppointments {
        id
        startsAt
        reason
        practitioner {
          fullName
        }
      }
      prescriptions {
        id
        display
        dosage
        refillsLeft
        supplyUntil
      }
      labValues {
        labOrderId
        code
        display
        value
        unit
        referenceLow
        referenceHigh
        flag
        measuredAt
      }
      timeline {
        id
        kind
        encounterId
        happenedAt
        visitType
        status
        text
        value
        unit
        practitioner {
          fullName
        }
      }
    }
  }
`);

type Patient = NonNullable<ResultOf<typeof RECORD>['patient']>;
export type LabValue = NonNullable<Patient['labValues']>[number];
export type Happening = NonNullable<Patient['timeline']>[number];

type Parts = 'upcomingAppointments' | 'prescriptions' | 'labValues' | 'timeline';

/** Each part comes from a service of its own, and says for itself when that one doesn't answer. */
export type PatientRecord = Omit<Patient, Parts> & { [P in Parts]: Answer<NonNullable<Patient[P]>> };

const UNEXPLAINED: Problem = {
  status: 500,
  detail: 'This part can’t be shown right now. Please try again.',
  correlationId: null,
};

/** Everything about a patient, with one question instead of five. */
export async function recordOf(id: string): Promise<Answer<PatientRecord>> {
  const answer = await ask(RECORD, { id });
  if (!answer.ok) {
    return answer;
  }
  const { data, problems } = answer.data;
  const { patient } = data;
  if (!patient) {
    return { ok: false, problem: problems['patient'] ?? UNEXPLAINED };
  }
  const part = <T>(name: Parts, found: T | null): Answer<T> =>
    found === null ? { ok: false, problem: problems[`patient.${name}`] ?? UNEXPLAINED } : { ok: true, data: found };
  return {
    ok: true,
    data: {
      ...patient,
      upcomingAppointments: part('upcomingAppointments', patient.upcomingAppointments),
      prescriptions: part('prescriptions', patient.prescriptions),
      labValues: part('labValues', patient.labValues),
      timeline: part('timeline', patient.timeline),
    },
  };
}
