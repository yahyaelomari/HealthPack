import type { paths } from '@/api/clinical';
import { draftInvoice } from './billing';
import { asked, type Call, found, only, own, pageOf, reasonIn, Refusal, service } from './routes';
import { changed, requireActive } from './scheduling';
import { coded } from './seed';
import { type Condition, type Encounter, newId, type Observation } from './world';

const { routes, on } = service<paths>();
export { routes as clinical };

on('get', '/api/v1/encounters', (call) => {
  only(call, 'PATIENT', 'PRACTITIONER');
  const patientId = asked(call, 'patientId');
  own(call, patientId);
  return pageOf(call, call.world.encounters.filter((one) => one.patientId === patientId), 'startedAt,desc', 'id,desc');
});
on('get', '/api/v1/encounters/{id}', (call) => encounterOf(call, 'id'));
on('get', '/api/v1/encounters/{encounterId}/observations', (call) => {
  const { id } = encounterOf(call, 'encounterId');
  return call.world.observations.filter((one) => one.encounterId === id);
});
on('get', '/api/v1/encounters/{encounterId}/conditions', (call) => {
  const { id } = encounterOf(call, 'encounterId');
  return call.world.conditions.filter((one) => one.encounterId === id);
});

on('post', '/api/v1/encounters', (call, { patientId, practitionerId, appointmentId = null, type, startedAt, reason = null }) => {
  only(call, 'PRACTITIONER');
  const { world, now } = call;
  requireActive(world, patientId);
  if (appointmentId && world.encounters.some((one) => one.appointmentId === appointmentId && one.status !== 'CANCELLED')) {
    throw new Refusal(409, `Appointment ${appointmentId} already has a visit`);
  }
  const encounter: Encounter = {
    id: newId(world),
    patientId,
    practitionerId,
    appointmentId,
    type,
    status: 'IN_PROGRESS',
    startedAt,
    endedAt: null,
    reason,
    cancelReason: null,
    createdAt: now,
    updatedAt: now,
    version: 0,
  };
  world.encounters.push(encounter);
  return encounter;
});

on('post', '/api/v1/encounters/{encounterId}/observations', (call, { code, value, unit, recordedAt }) => {
  const encounterId = openVisit(call, call.part('encounterId')).id;
  if (!Number.isFinite(value)) {
    throw new Refusal(400, 'The value has to be a number');
  }
  const { world, now } = call;
  const display = known(code);
  const observation: Observation = {
    id: newId(world),
    encounterId,
    code,
    display,
    value,
    unit,
    recordedAt,
    createdAt: now,
    updatedAt: now,
    version: 0,
  };
  world.observations.push(observation);
  return observation;
});

on('post', '/api/v1/encounters/{encounterId}/conditions', (call, { code, onsetDate, recordedAt }) => {
  const encounterId = openVisit(call, call.part('encounterId')).id;
  const { world, now } = call;
  const condition: Condition = {
    id: newId(world),
    encounterId,
    code,
    display: known(code),
    clinicalStatus: 'ACTIVE',
    onsetDate: onsetDate ?? null,
    recordedAt,
    createdAt: now,
    updatedAt: now,
    version: 0,
  };
  world.conditions.push(condition);
  return condition;
});

on('post', '/api/v1/conditions/{id}/resolve', (call) => {
  only(call, 'PRACTITIONER');
  const condition = found(call.world.conditions, call.part('id'), 'condition');
  if (condition.clinicalStatus === 'RESOLVED') {
    throw new Refusal(409, 'This diagnosis is resolved already');
  }
  return changed(condition, call.now, { clinicalStatus: 'RESOLVED' });
});

on('post', '/api/v1/encounters/{id}/finish', (call, { endedAt }) => {
  const visit = changed(openVisit(call, call.part('id')), call.now, { status: 'FINISHED', endedAt });
  draftInvoice(call.world, visit, call.now);
  return visit;
});
on('post', '/api/v1/encounters/{id}/cancel', (call, body) =>
  changed(openVisit(call, call.part('id')), call.now, { status: 'CANCELLED', cancelReason: reasonIn(body) }),
);

function encounterOf(call: Call, name: string): Encounter {
  only(call, 'PATIENT', 'PRACTITIONER');
  const encounter = found(call.world.encounters, call.part(name), 'encounter');
  own(call, encounter.patientId);
  return encounter;
}

/** Only an open visit can be written in. */
export function openVisit(call: Call, id: string): Encounter {
  only(call, 'PRACTITIONER');
  const encounter = found(call.world.encounters, id, 'encounter');
  if (encounter.status !== 'IN_PROGRESS') {
    throw new Refusal(409, `Encounter ${id} is no longer in progress`);
  }
  return encounter;
}

export function known(code: string): string {
  const { display } = coded(code);
  if (display === code) {
    throw new Refusal(400, `The code ${code} does not exist`);
  }
  return display;
}
