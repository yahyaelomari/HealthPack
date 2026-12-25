import type { components, paths } from '@/api/chat';
import { documentOf } from './papers';
import { type Call, found, only, pageOf, Refusal, service } from './routes';
import { later } from './seed';
import { idAfter, idOf, isWritten, type Message, newId, type Room, type Side, type World } from './world';

/** As long as somebody needs to read a short message and answer it. */
const ANSWER_TAKES = 5_000;
const PREPARED = '\n\n(A prepared answer: nobody is behind this preview.)';

const { routes, on } = service<paths>();
export { routes as chat };

on('get', '/api/v1/chat/rooms', (call) => {
  only(call, 'PATIENT', 'PRACTITIONER');
  return pageOf(call, call.world.rooms.filter((one) => isIn(call, one)).map((one) => shown(call, one)), 'lastActivityAt,desc');
});

on('post', '/api/v1/chat/rooms', (call, { patientId, practitionerId, assistant }) => {
  only(call, 'PATIENT', 'PRACTITIONER');
  const { world, who, now } = call;
  const wanted = {
    type: assistant ? ('ASSISTANT' as const) : ('CARE' as const),
    patientId: who.patientId ?? patientId ?? '',
    practitionerId: assistant ? null : (who.practitionerId ?? practitionerId ?? null),
  };
  found(world.patients, wanted.patientId, 'patient');
  let room = world.rooms.find(
    (one) => one.type === wanted.type && one.patientId === wanted.patientId && one.practitionerId === wanted.practitionerId,
  );
  if (!room) {
    room = { id: newId(world), ...wanted, status: 'OPEN', openedAt: now };
    world.rooms.push(room);
  } else if (who.role === 'PRACTITIONER') {
    room.status = 'OPEN';
  }
  return shown(call, room);
});

on('post', '/api/v1/chat/rooms/{id}/close', (call) => {
  only(call, 'PRACTITIONER');
  const room = roomOf(call);
  room.status = 'CLOSED';
  return shown(call, room);
});

on('get', '/api/v1/chat/rooms/{id}/messages', (call) => {
  const { id } = roomOf(call);
  const newestFirst = messagesIn(call.world, id).toReversed();
  const before = call.query.get('before');
  const older = before ? newestFirst.slice(newestFirst.findIndex((one) => one.id === before) + 1) : newestFirst;
  const size = Number(call.query.get('size') ?? 50);
  return { messages: older.slice(0, size), more: older.length > size };
});

on('post', '/api/v1/chat/rooms/{id}/messages', (call, { body, clientId }) => {
  const { world, now } = call;
  const room = roomOf(call);
  const known = world.messages.find((one) => one.clientId === clientId && one.roomId === room.id);
  if (known) {
    return known;
  }
  if (room.status === 'CLOSED') {
    throw new Refusal(409, 'This chat is closed and takes no more messages');
  }
  if (room.type === 'ASSISTANT' && !mayRead(world)) {
    throw new Refusal(403, `Patient ${room.patientId} doesn't allow the assistant`);
  }
  const mine = sideOf(call);
  world.messages.filter((one) => one.roomId === room.id && one.sender !== mine).forEach((one) => (one.read = true));
  const message: Message = { id: newId(world), roomId: room.id, sender: mine, sentAt: now, clientId, read: false, body, citations: [] };
  world.messages.push(message);
  return message;
});

const sideOf = ({ who }: Call): Side => (who.role === 'PATIENT' ? 'PATIENT' : 'PRACTITIONER');
const isIn = ({ who }: Call, room: Room) =>
  who.role === 'PATIENT' ? room.patientId === who.patientId : room.practitionerId === who.practitionerId;
const mayRead = (world: World) => world.consents.some((one) => one.withdrawnAt === null);
const messagesIn = (world: World, roomId: string) =>
  world.messages.filter((one) => one.roomId === roomId).toSorted((a, b) => a.sentAt.localeCompare(b.sentAt));

function roomOf(call: Call): Room {
  only(call, 'PATIENT', 'PRACTITIONER');
  const room = found(call.world.rooms, call.part('id'), 'room');
  if (!isIn(call, room)) {
    throw new Refusal(404, `Chat room ${room.id} not found`);
  }
  return room;
}

function shown(call: Call, { openedAt, ...room }: Room): components['schemas']['RoomResponse'] {
  const messages = messagesIn(call.world, room.id);
  return {
    ...room,
    lastActivityAt: messages.at(-1)?.sentAt ?? openedAt,
    unread: messages.filter((one) => one.sender !== sideOf(call) && !one.read).length,
    online: room.type === 'CARE' ? true : null,
    answering: false,
  };
}

/** What the visitor wrote and nobody answered yet. When the visitor speaks for both sides, nobody else does. */
function waiting(world: World): { room: Room; message: Message }[] {
  const written = world.messages.filter(({ id }) => isWritten(id));
  return written.flatMap((message) => {
    const room = world.rooms.find((one) => one.id === message.roomId);
    const both = written.some((one) => one.roomId === message.roomId && one.sender !== message.sender);
    const answered = world.messages.some((one) => one.id === idAfter(message.id, 0));
    return room && !both && !answered ? [{ room, message }] : [];
  });
}

export const isTyping = (world: World, roomId: string) => waiting(world).some(({ room }) => room.id === roomId && room.type === 'CARE');

/** Writes what the other side had time for until now. */
export function othersAnswer(world: World, now: string): void {
  for (const { room, message } of waiting(world)) {
    const sentAt = later(message.sentAt, ANSWER_TAKES);
    if (sentAt > now) {
      continue;
    }
    message.read = true;
    const { body, citations = [] } = answerTo(room, message);
    const other: Side = message.sender === 'PATIENT' ? 'PRACTITIONER' : 'PATIENT';
    const sender = room.type === 'ASSISTANT' ? 'ASSISTANT' : other;
    const id = idAfter(message.id, 0);
    world.messages.push({ id, roomId: room.id, sender, sentAt, clientId: id, read: false, body: body + PREPARED, citations });
  }
}

interface Prepared {
  about: RegExp;
  body: string;
  citations?: Message['citations'];
}

const LAST_REPORT = documentOf('LAB_REPORT', idOf('12', 5));
const AMLODIPINE = documentOf('PRESCRIPTION', idOf('14', 2));

const ASSISTANT: Prepared[] = [
  {
    about: /potassium|lab|blood test|result|creatinine|kidney|analyse|bilan|résultat|créatinine|rein|بوتاسيوم|تحليل|تحاليل|نتيجة|نتائج|كرياتينين|الدم|كلى|كلية/i,
    body: 'Your last report shows a potassium of 6.6 mmol/L. The normal range ends at 5.1, so this is far too high, and your practitioner was told at once. Creatinine is a little above normal too. Please speak with your practitioner today, and don’t change your drugs by yourself.',
    citations: [{ documentId: LAST_REPORT, page: 1, quote: 'Potassium [Moles/volume] in Serum or Plasma 6.6 mmol/L' }],
  },
  {
    about: /amlodipine|lisinopril|tablet|pill|drug|medicine|prescri|comprim|médicament|ordonnance|دواء|أدوية|أدويتي|دوائي|قرص|أقراص|وصفة/i,
    body: 'You were prescribed amlodipine 5 mg, one tablet each evening, for your blood pressure. It is ready at the pharmacy.',
    citations: [{ documentId: AMLODIPINE, page: 1, quote: '1 tablet each evening' }],
  },
];
const DOESNT_KNOW = 'I can’t find anything about this in your documents. Try a question about your lab results or your drugs.';

const DOCTOR: Prepared[] = [
  { about: /pain|fever|cough|dizzy|breath|worse|douleur|mal |fièvre|toux|vertige|souffle|ألم|وجع|حرارة|حمى|سعال|دوخة|دوار|تنفس/i, body: 'I’m sorry to hear that. Since when do you have it? If it gets worse, please don’t wait for me and call the emergency number.' },
  { about: /tablet|pill|drug|medicine|dose|refill|comprim|médicament|ordonnance|دواء|أدوية|دوائي|قرص|أقراص|جرعة|وصفة/i, body: 'Please go on as it says on the prescription, and don’t stop anything by yourself. We’ll look at it together at your next appointment.' },
  { about: /result|lab|blood|potassium|résultat|analyse|sang|نتيجة|نتائج|تحليل|تحاليل|بوتاسيوم/i, body: 'I have seen your results. The potassium is too high, so I would like to repeat the test this week.' },
  { about: /appointment|book|come|time|rendez-vous|venir|heure|موعد|حجز|الحضور|الساعة/i, body: 'You can choose a free time under “Book”. I’ll confirm it as soon as I see it.' },
];
const DOCTOR_ELSE = 'Thank you for your message. I’ll have a look at your record and write to you again.';
const PATIENT_ELSE = 'Thank you, doctor. I’ll do that.';

function answerTo({ type }: Room, { sender, body }: Message): Omit<Prepared, 'about'> {
  if (type === 'ASSISTANT') {
    return ASSISTANT.find(({ about }) => about.test(body)) ?? { body: DOESNT_KNOW };
  }
  if (sender === 'PRACTITIONER') {
    return { body: PATIENT_ELSE };
  }
  return DOCTOR.find(({ about }) => about.test(body)) ?? { body: DOCTOR_ELSE };
}
