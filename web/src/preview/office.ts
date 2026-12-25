import { createHash } from 'node:crypto';
import type { components, paths as AuditPaths } from '@/api/audit';
import type { components as MessageParts, paths as MessagePaths } from '@/api/notification';
import { type Call, only, own, pageOf, Refusal, service } from './routes';
import { later } from './seed';
import { type Check, idOf, type World } from './world';

type Entry = components['schemas']['AuditEntryResponse'];
type Notification = MessageParts['schemas']['NotificationResponse'];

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
    throw new Refusal(404, 'The audit log has not been checked yet');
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
  throw new Refusal(404, 'Messages in the browser are not set up here');
});

function theirOwn(call: Call): string {
  only(call, 'PATIENT');
  const patientId = call.part('patientId');
  own(call, patientId);
  return patientId;
}

messages.on('get', '/api/v1/notifications', (call) => {
  only(call, 'ADMIN');
  const status = call.query.get('status');
  const wanted = sentIn(call.world, call.now).filter((one) => !status || one.status === status);
  return pageOf(call, wanted, 'createdAt,desc', 'id,desc');
});

const HOUR = 3_600_000;
/** How long a message is on its way. */
const DELIVERY = 5_000;

const DIGITS: Record<Notification['template'], string> = {
  APPOINTMENT_BOOKED: 'f1',
  APPOINTMENT_MOVED: 'f2',
  APPOINTMENT_CANCELLED: 'f3',
  APPOINTMENT_REMINDER: 'f4',
  LAB_RESULT_CRITICAL: 'f5',
  CHAT_MESSAGE: 'f6',
  PAYMENT_RECEIVED: 'f7',
};

/** Two that were not sent, so that an administrator sees what that looks like: a wrong number, and somebody who wants none. */
const NOT_SENT: Record<string, Notification['status']> = {
  [idOf('b', 7)]: 'FAILED',
  [idOf('b', 8)]: 'SUPPRESSED',
};

/** What notification-service would have been asked to send until now. */
function sentIn(world: World, now: string): Notification[] {
  const message = (
    template: Notification['template'],
    subject: string,
    createdAt: string,
    recipientId: string,
    recipientType: Notification['recipientType'] = 'PATIENT',
  ): Notification => ({
    id: DIGITS[template] + subject.slice(2),
    recipientType,
    recipientId,
    template,
    priority: template === 'LAB_RESULT_CRITICAL' ? 'CRITICAL' : 'ROUTINE',
    status: later(createdAt, DELIVERY) > now ? 'PENDING' : (NOT_SENT[recipientId] ?? 'SENT'),
    nextAttemptAt: createdAt,
    createdAt,
    correlationId: null,
  });
  const all = [
    ...world.appointments.flatMap((one) => {
      const reminder = later(one.slotStart, -24 * HOUR);
      const isOff = one.status === 'CANCELLED';
      return [
        message('APPOINTMENT_BOOKED', one.id, one.createdAt, one.patientId),
        ...(isOff ? [message('APPOINTMENT_CANCELLED', one.id, one.updatedAt, one.patientId)] : []),
        ...(one.createdAt < reminder && !(isOff && one.updatedAt < reminder)
          ? [message('APPOINTMENT_REMINDER', one.id, reminder, one.patientId)]
          : []),
      ];
    }),
    ...world.facts.flatMap(({ type, at, subject, patientId }, index) => {
      if (type === 'appointment.moved' && patientId) {
        // One appointment can be moved several times
        return [message('APPOINTMENT_MOVED', `00${String(index).padStart(6, '0')}${subject.slice(8)}`, at, patientId)];
      }
      const order = type === 'lab-result.critical' && world.labOrders.find(({ id }) => id === subject);
      return order ? [message('LAB_RESULT_CRITICAL', order.id, at, order.practitionerId, 'PRACTITIONER')] : [];
    }),
    ...world.payments.flatMap(({ id, invoiceId, status, paidAt }) => {
      const patientId = world.invoices.find((one) => one.id === invoiceId)?.patientId;
      return status === 'PAID' && paidAt && patientId ? [message('PAYMENT_RECEIVED', id, paidAt, patientId)] : [];
    }),
    ...world.rooms.flatMap((room) => {
      const written = world.messages.filter(({ roomId }) => roomId === room.id).toSorted((a, b) => a.sentAt.localeCompare(b.sentAt));
      // Several messages in a row give one notice, as in chat-service
      return written
        .filter(({ sender }, index) => sender !== written[index - 1]?.sender)
        .flatMap(({ id, sender, sentAt }) => {
          if (sender === 'PRACTITIONER') {
            return [message('CHAT_MESSAGE', id, sentAt, room.patientId)];
          }
          return sender === 'PATIENT' && room.practitionerId
            ? [message('CHAT_MESSAGE', id, sentAt, room.practitionerId, 'PRACTITIONER')]
            : [];
        });
    }),
  ];
  return all.filter(({ createdAt }) => createdAt <= now);
}
