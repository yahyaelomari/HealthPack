import { createHash } from 'node:crypto';
import type { components, paths as AuditPaths } from '@/api/audit';
import type { paths as MessagePaths } from '@/api/notification';
import { type Call, only, own, pageOf, Refusal, service } from './routes';
import type { Check, World } from './world';

type Entry = components['schemas']['AuditEntryResponse'];

const audit = service<AuditPaths>();
const messages = service<MessagePaths>();
export { audit, messages };

audit.on('get', '/api/v1/audit/entries', (call) => {
  only(call, 'ADMIN');
  const { query } = call;
  const same = (value: string | null, name: string) => !query.get(name) || value === query.get(name);
  const wanted = chainOf(call.world).filter(
    (one) =>
      same(one.patientId, 'patientId') &&
      same(one.actor, 'actor') &&
      same(one.type, 'type') &&
      one.occurredAt >= (query.get('from') ?? '') &&
      one.occurredAt < (query.get('until') ?? '9999'),
  );
  const { page, content } = pageOf(call, wanted.toReversed());
  return { content, page };
});

audit.on('get', '/api/v1/audit/verification', (call) => {
  only(call, 'ADMIN');
  if (!call.world.check) {
    throw new Refusal(404, 'The log was not checked yet');
  }
  return call.world.check;
});
audit.on('post', '/api/v1/audit/verification', (call) => {
  only(call, 'ADMIN');
  const chain = chainOf(call.world);
  const check: Check = {
    checkedAt: call.now,
    intact: true,
    entries: chain.length,
    lastHash: chain.at(-1)?.hash ?? '',
    brokenAt: null,
    problem: null,
  };
  call.world.check = check;
  return check;
});

audit.on('get', '/api/v1/audit/patients/{patientId}/export', (call) => {
  only(call, 'ADMIN');
  const theirs = chainOf(call.world).filter((one) => one.patientId === call.part('patientId'));
  const rows = theirs.map((one) => [one.position, one.occurredAt, one.source, one.type, one.subject, one.actor ?? '', one.hash].join(','));
  return ['position,occurred_at,source,type,subject,actor,hash', ...rows, ''].join('\r\n');
});

/** Each entry's hash covers the one before it, as in audit-service: whoever changes an old one breaks all that follow. */
function chainOf(world: World): Entry[] {
  let previous = '0'.repeat(64);
  return world.facts
    .toSorted((a, b) => a.at.localeCompare(b.at))
    .map(({ at, type, subject, patientId, actor }, index) => {
      const entry = { position: index + 1, occurredAt: at, source: sourceOf(type), type, subject, patientId, actor, correlationId: null };
      previous = createHash('sha256').update(previous).update(JSON.stringify(entry)).digest('hex');
      return { ...entry, hash: previous };
    });
}

const SOURCES: [begins: string, source: string][] = [
  ['patient.', 'patient-service'],
  ['consent.', 'identity-service'],
  ['practitioner.', 'scheduling-service'],
  ['appointment.', 'scheduling-service'],
  ['lab-', 'lab-service'],
  ['prescription.', 'pharmacy-service'],
  ['invoice.', 'billing-service'],
  ['claim.', 'billing-service'],
  ['chat-', 'chat-service'],
];
const sourceOf = (type: string) => SOURCES.find(([begins]) => type.startsWith(begins))?.[1] ?? 'clinical-service';

messages.on('get', '/api/v1/notifications/preferences/{patientId}', (call) => {
  const patientId = theirOwn(call);
  const usual = { emailEnabled: true, smsEnabled: false, quietStart: null, quietEnd: null, timeZone: call.world.zone };
  return call.world.preferences[patientId] ?? usual;
});
messages.on('put', '/api/v1/notifications/preferences/{patientId}', (call, { quietStart = null, quietEnd = null, ...rest }) => {
  const preferences = { ...rest, quietStart, quietEnd };
  call.world.preferences[theirOwn(call)] = preferences;
  return preferences;
});
// Messages in the browser need a server that sends them
messages.on('get', '/api/v1/push-subscriptions/key', () => {
  throw new Refusal(404, 'Messages in the browser are off in the preview');
});

function theirOwn(call: Call): string {
  only(call, 'PATIENT');
  const patientId = call.part('patientId');
  own(call, patientId);
  return patientId;
}
