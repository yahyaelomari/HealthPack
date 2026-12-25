import type { paths as IdentityPaths } from '@/api/identity';
import type { components, paths as PatientPaths } from '@/api/patient';
import { asked, type Call, found, only, own, pageOf, type Person, Refusal, service } from './routes';
import { changed } from './scheduling';
import { ageOn } from './seed';
import { idOf, newId, type Patient } from './world';

const NOBODY = { patientId: null, practitionerId: null };

export const PEOPLE: readonly Person[] = [
  { subject: idOf('a', 1), username: 'pat.jones', role: 'PATIENT', patientId: idOf('b', 1), practitionerId: null },
  { subject: idOf('a', 2), username: 'dr.doe', role: 'PRACTITIONER', patientId: null, practitionerId: idOf('c', 1) },
  { subject: idOf('a', 3), username: 'sam.lee', role: 'PHARMACIST', ...NOBODY },
  { subject: idOf('a', 4), username: 'alex.kim', role: 'ADMIN', ...NOBODY },
];

const identity = service<IdentityPaths>();
const patients = service<PatientPaths>();
export { identity, patients };

identity.on('get', '/api/v1/identity/me', ({ who }) => ({
  subject: who.subject,
  username: who.username,
  roles: [who.role],
  patientId: who.patientId,
  practitionerId: who.practitionerId,
}));

identity.on('get', '/api/v1/consents', (call) => {
  own(call, asked(call, 'patientId'));
  return [stateOf(call)];
});
identity.on('get', '/api/v1/consents/history', (call) => {
  own(call, asked(call, 'patientId'));
  return pageOf(call, call.world.consents, 'grantedAt,desc');
});
// Allowing twice or taking back twice changes nothing
identity.on('put', '/api/v1/consents/{scope}', (call) => {
  only(call, 'PATIENT');
  const { world, now } = call;
  if (!stateOf(call).granted) {
    world.consents.push({ id: newId(world), scope: 'AI_ASSISTANT', grantedAt: now, withdrawnAt: null });
  }
  return stateOf(call);
});
identity.on('delete', '/api/v1/consents/{scope}', (call) => {
  only(call, 'PATIENT');
  const given = call.world.consents.find((one) => one.withdrawnAt === null);
  if (given) {
    given.withdrawnAt = call.now;
  }
  return undefined;
});

function stateOf({ world }: Call) {
  const last = world.consents.at(-1);
  const granted = last !== undefined && last.withdrawnAt === null;
  return { scope: 'AI_ASSISTANT' as const, granted, since: (granted ? last.grantedAt : last?.withdrawnAt) ?? null };
}

identity.on('post', '/api/v1/identity/links', (call, { subject, type, targetId }) => {
  only(call, 'ADMIN');
  const { world, now } = call;
  found<{ id: string }>(type === 'PATIENT' ? world.patients : world.practitioners, targetId, type.toLowerCase());
  const taken = PEOPLE.some((one) => one.subject === subject || targetId === one.patientId || targetId === one.practitionerId);
  if (taken || world.links.some((one) => one.subject === subject || one.targetId === targetId)) {
    throw new Refusal(409, 'This login or this record is linked already');
  }
  const link = { id: newId(world), subject, type, targetId, createdAt: now };
  world.links.push(link);
  return link;
});

patients.on('get', '/api/v1/patients', (call) => {
  only(call, 'ADMIN', 'PRACTITIONER', 'PHARMACIST');
  const { query } = call;
  const begins = (value: string, name: string) => value.toLowerCase().startsWith((query.get(name) ?? '').trim().toLowerCase());
  const same = (value: string, name: string) => !query.get(name) || value === query.get(name);
  const matching = call.world.patients.filter(
    (one) =>
      begins(one.lastName, 'lastName') &&
      begins(one.firstName, 'firstName') &&
      same(one.mrn, 'mrn') &&
      same(one.birthDate, 'birthDate') &&
      same(one.gender, 'gender') &&
      same(one.status, 'status'),
  );
  return pageOf(call, matching, 'lastName', 'firstName', 'id');
});

patients.on('get', '/api/v1/patients/{id}', (call) => {
  own(call, call.part('id'));
  return found(call.world.patients, call.part('id'), 'patient');
});

patients.on('post', '/api/v1/patients', (call, request) => {
  only(call, 'ADMIN');
  const { world, now } = call;
  const number = String(world.patients.length + 1).padStart(6, '0');
  const patient: Patient = {
    id: newId(world),
    mrn: `P-${world.day.slice(0, 4)}-${number}`,
    ...detailsOf(request, world.day),
    status: 'ACTIVE',
    deceasedDate: null,
    createdAt: now,
    updatedAt: now,
    version: 0,
  };
  world.patients.push(patient);
  return patient;
});

patients.on('put', '/api/v1/patients/{id}', (call, request) => {
  const patient = forOffice(call);
  if (patient.version !== call.seen) {
    throw new Refusal(409, 'This patient record was changed by someone else — reload and try again');
  }
  return changed(patient, call.now, detailsOf(request, call.world.day));
});

patients.on('post', '/api/v1/patients/{id}/deactivate', (call) => {
  const patient = forOffice(call);
  requireStatus(patient, 'ACTIVE');
  return changed(patient, call.now, { status: 'INACTIVE' });
});
patients.on('post', '/api/v1/patients/{id}/reactivate', (call) => {
  const patient = forOffice(call);
  requireStatus(patient, 'INACTIVE');
  return changed(patient, call.now, { status: 'ACTIVE' });
});

patients.on('post', '/api/v1/patients/{id}/record-death', (call, { dateOfDeath }) => {
  const patient = forOffice(call);
  if (patient.status === 'DECEASED' || patient.status === 'MERGED') {
    requireStatus(patient, 'ACTIVE');
  }
  if (!(dateOfDeath >= patient.birthDate && dateOfDeath <= call.now.slice(0, 10))) {
    throw new Refusal(400, 'The day has to be between the birth and today');
  }
  // In the real system scheduling-service hears of it through Kafka
  call.world.appointments
    .filter((one) => one.patientId === patient.id && one.slotStart > call.now && ['REQUESTED', 'CONFIRMED'].includes(one.status))
    .forEach((one) => changed(one, call.now, { status: 'CANCELLED', cancelReason: 'The patient has died' }));
  return changed(patient, call.now, { status: 'DECEASED', deceasedDate: dateOfDeath });
});

function forOffice(call: Call): Patient {
  only(call, 'ADMIN');
  return found(call.world.patients, call.part('id'), 'patient');
}

function requireStatus(patient: Patient, status: Patient['status']): void {
  if (patient.status !== status) {
    throw new Refusal(409, `This patient is ${patient.status}`);
  }
}

function detailsOf(request: components['schemas']['RegisterPatientRequest'], day: string) {
  const { firstName, lastName, birthDate, gender, contact } = request;
  if (firstName === '' || lastName === '' || !(birthDate <= day)) {
    throw new Refusal(400, 'Please fill in the names and a birth date that is not in the future');
  }
  return { firstName, lastName, fullName: `${firstName} ${lastName}`, birthDate, age: ageOn(day, birthDate), gender, contact };
}
