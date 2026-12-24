import codes from './codes.json';
import { resultsOf } from './laboratory';
import { takenBy } from './pharmacy';
import { type Call, found, only, own, Refusal } from './routes';
import type { World } from './world';

const NEXT = 5;
const LATEST = 10;
const MOST_FOUND = 20;

/**
 * Stands in for bff-graphql. The web app asks a handful of questions, known by their names, so nothing here has to
 * understand GraphQL. Fields that weren't asked for do no harm.
 */
export function answerQuestion(call: Call, { query, variables }: { query: string; variables: Record<string, unknown> }) {
  const name = /^\s*query (\w+)/.exec(query)?.[1];
  const text = String(variables['text'] ?? '');
  switch (name) {
    case 'Record':
      return { patient: recordOf(call, String(variables['id'])) };
    case 'Names':
      return { patients: (variables['ids'] as string[]).map((id) => call.world.patients.find((one) => one.id === id) ?? null) };
    case 'Find':
      return { concepts: search(call, variables['category'] as Category, text) };
    case 'FindLabTests':
      return { panels: search(call, 'PANEL', text), single: search(call, 'MEASUREMENT', text) };
    default:
      throw new Refusal(501, 'The preview has no answer to this question yet');
  }
}

function recordOf(call: Call, id: string) {
  only(call, 'PATIENT', 'PRACTITIONER');
  own(call, id);
  const { world, now } = call;
  const patient = found(world.patients, id, 'patient');
  const coming = world.appointments
    .filter((one) => one.patientId === id && one.slotStart > now && ['REQUESTED', 'CONFIRMED'].includes(one.status))
    .toSorted((a, b) => a.slotStart.localeCompare(b.slotStart));
  return {
    ...patient,
    deceasedOn: patient.deceasedDate,
    closed: patient.status !== 'ACTIVE',
    upcomingAppointments: coming
      .slice(0, NEXT)
      .map((one) => ({ id: one.id, startsAt: one.slotStart, reason: one.reason, practitioner: nameOf(world, one.practitionerId) })),
    prescriptions: takenBy(world, id, now).toSorted((a, b) => b.issuedAt.localeCompare(a.issuedAt)),
    labValues: newestValues(world, id),
    timeline: timelineOf(world, id).slice(0, LATEST),
  };
}

function newestValues(world: World, patientId: string) {
  const newestFirst = resultsOf(world, patientId).toSorted((a, b) => b.measuredAt.localeCompare(a.measuredAt));
  return newestFirst
    .filter(({ code }, index) => newestFirst.findIndex((one) => one.code === code) === index)
    .map((one) => ({
      ...one,
      value: String(one.value),
      referenceLow: one.referenceLow === null ? null : String(one.referenceLow),
      referenceHigh: one.referenceHigh === null ? null : String(one.referenceHigh),
    }));
}

function timelineOf(world: World, patientId: string) {
  const nothing = { visitType: null, status: null as string | null, code: null as string | null, value: null as string | null, unit: null as string | null, practitioner: null as { fullName: string } | null };
  const visits = world.encounters.filter((one) => one.patientId === patientId && one.status !== 'CANCELLED');
  const during = ({ encounterId }: { encounterId: string }) => visits.some(({ id }) => id === encounterId);
  return [
    ...visits.map((one) => ({
      ...nothing,
      id: one.id,
      kind: 'VISIT',
      encounterId: one.id,
      happenedAt: one.startedAt,
      visitType: one.type,
      status: one.status,
      text: one.reason,
      practitioner: nameOf(world, one.practitionerId),
    })),
    ...world.observations.filter(during).map((one) => ({
      ...nothing,
      id: one.id,
      kind: 'OBSERVATION',
      encounterId: one.encounterId,
      happenedAt: one.recordedAt,
      code: one.code,
      text: one.display,
      value: String(one.value),
      unit: one.unit,
    })),
    ...world.conditions.filter(during).map((one) => ({
      ...nothing,
      id: one.id,
      kind: 'CONDITION',
      encounterId: one.encounterId,
      happenedAt: one.recordedAt,
      status: one.clinicalStatus,
      code: one.code,
      text: one.display,
    })),
    ...world.labOrders
      .filter((one) => one.patientId === patientId && one.status === 'RESULTED')
      .map((one) => {
        const results = world.labResults.filter(({ labOrderId }) => labOrderId === one.id);
        return {
          ...nothing,
          id: one.id,
          kind: 'LAB_REPORT',
          encounterId: one.encounterId,
          happenedAt: results[0]?.measuredAt ?? one.orderedAt,
          status: worst(results.map(({ flag }) => flag)),
          code: one.code,
          text: one.display,
        };
      }),
  ].toSorted((a, b) => b.happenedAt.localeCompare(a.happenedAt));
}

function worst(flags: (string | null)[]): string | null {
  if (flags.some((flag) => flag?.startsWith('CRITICAL'))) {
    return 'CRITICAL';
  }
  if (flags.some((flag) => flag === 'HIGH' || flag === 'LOW')) {
    return 'ABNORMAL';
  }
  return flags.includes('NORMAL') ? 'NORMAL' : null;
}

function nameOf(world: World, practitionerId: string) {
  const { fullName } = found(world.practitioners, practitionerId, 'practitioner');
  return { fullName };
}

type Category = 'DIAGNOSIS' | 'MEASUREMENT' | 'PANEL' | 'DRUG';

/** As terminology-service does it: every word has to be in the text, or the code begins like this. Those come first. */
function search(call: Call, category: Category, typed: string) {
  only(call, 'PRACTITIONER');
  const text = typed.trim().toLowerCase();
  if (text.length < 2) {
    throw new Refusal(400, 'Please type at least two characters');
  }
  const words = text.split(/\s+/);
  const rank = ([code = '', display = '']: string[]) => {
    if (code.toLowerCase().startsWith(text)) {
      return 0;
    }
    return display.toLowerCase().startsWith(text) ? 1 : 2;
  };
  return codes[category]
    .filter((one) => rank(one) === 0 || words.every((word) => one[1]?.toLowerCase().includes(word)))
    .toSorted((a, b) => rank(a) - rank(b) || (a[1]?.length ?? 0) - (b[1]?.length ?? 0))
    .slice(0, MOST_FOUND)
    .map(([code = '', display = '', unit = null]) => ({ code, display, unit }));
}
