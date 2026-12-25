import { NextRequest } from 'next/server';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { CookieJar } from '../../test/cookies';
import { redirectOf } from '../../test/gateway';
import { be, DOE, ELENA, form, good, MORNING, pass, PAT, visit } from '../../test/preview';
import { checkNow } from '@/app/(signed-in)/audit/actions';
import { GET as exportHistory } from '@/app/(signed-in)/audit/patients/[id]/export/route';
import { addLine, answerClaim, issue, markVoid, removeLine, submitClaim } from '@/app/(signed-in)/billing/actions';
import { closeRoom, history, openRoom, send } from '@/app/(signed-in)/chat/actions';
import { GET as openFile } from '@/app/(signed-in)/documents/[id]/file/route';
import { pay } from '@/app/(signed-in)/invoices/actions';
import { linkLogin } from '@/app/(signed-in)/link-login-action';
import { pushKey, savePreferences } from '@/app/(signed-in)/messages/actions';
import { change, recordDeath, register, setActive } from '@/app/(signed-in)/patients/actions';
import { register as registerPractitioner, saveContact, saveHours } from '@/app/(signed-in)/practitioners/actions';
import { decideAboutAssistant } from '@/app/(signed-in)/privacy/actions';
import { finishVisit, orderTest, startVisit } from '@/app/(signed-in)/visits/actions';
import { GET as pdf } from '@/app/preview/documents/[id]/route';
import { GET as news } from '@/app/preview/news/route';
import { pretendToPay } from '@/app/preview/pay/[id]/actions';
import { nextAppointment, practitioners } from '@/lib/appointments';
import { entriesFor, lastCheck } from '@/lib/audit';
import { roomsOf } from '@/lib/chat';
import { documentsOf } from '@/lib/documents';
import { invoice, invoicesIn, invoicesOf, prices } from '@/lib/invoices';
import { claimsOf, paymentsOf, stuckPayments } from '@/lib/payments';
import { clinicTimes } from '@/lib/times';

const jar = vi.hoisted(() => ({ current: undefined as unknown }));
vi.mock('next/headers', () => ({ cookies: async () => jar.current }));
vi.mock('next/cache', () => ({ revalidatePath: () => undefined }));

const times = clinicTimes('UTC', MORNING);
let cookies: CookieJar;
const become = (username: string) => be(username, cookies);

beforeEach(async () => {
  cookies = await visit('pat.jones');
  jar.current = cookies;
});

afterEach(() => vi.useRealTimers());

const newsSince = async (since: Date) => {
  const cookie = [...cookies.values].map(([name, value]) => `${name}=${value}`).join('; ');
  const address = `http://localhost:3030/preview/news?since=${since.toISOString()}`;
  return (await (await news(new NextRequest(address, { headers: { cookie } }))).json()) as { news: unknown[]; until: string };
};

describe('invoices', () => {
  it('are paid once, on a page that takes no card', async () => {
    const { invoices } = good(await invoicesOf(PAT, 0));
    expect(invoices.map(({ status }) => status)).toEqual(['ISSUED', 'ISSUED', 'ISSUED', 'VOID']);
    const id = invoices[0]?.id ?? '';
    expect(good(await invoice(id))).toMatchObject({ amountDue: { cents: 4500, currency: 'EUR' } });

    const page = await redirectOf(pay(id));
    expect(await redirectOf(pay(id)), 'the same page again').toBe(page);
    const payment = /pay\/([^?]+)/.exec(page)?.[1] ?? '';
    expect(await redirectOf(pretendToPay(payment, id))).toBe(`/invoices/${id}?paid`);

    expect(good(await invoice(id)).status).toBe('PAID');
    expect(good(await paymentsOf(id))).toMatchObject([{ status: 'PAID' }]);
    expect(await pretendToPay(payment, id)).toMatchObject({ status: 409 });
    expect(await pay(id)).toMatchObject({ status: 409 });
    expect(good(await documentsOf(PAT, 0)).documents[0]?.type).toBe('RECEIPT');
  });

  it('begin as a draft after a visit, which only the office sees', async () => {
    await become('dr.doe');
    const visitId = (await redirectOf(startVisit({ patientId: PAT }, form({ type: 'VIRTUAL' })))).replace('/visits/', '');
    await redirectOf(finishVisit(visitId));
    expect(await invoicesIn('DRAFT', 0)).toMatchObject({ ok: false, problem: { status: 403 } });

    await become('alex.kim');
    const [draft] = good(await invoicesIn('DRAFT', 0)).invoices;
    const id = draft?.id ?? '';
    expect(draft).toMatchObject({ encounterId: visitId, patientName: 'Pat Jones', total: { cents: 4500 } });
    expect(good(await prices())).toHaveLength(15);
    expect(await addLine(id, null, form({ code: 'ECG', quantity: '2' }))).toBeNull();
    expect(await addLine(id, null, form({ code: 'GOLD', quantity: '1' }))).toMatchObject({ status: 400 });
    const [visitLine] = good(await invoice(id)).lines;
    expect(await removeLine(id, visitLine?.id ?? '')).toBeNull();
    expect(await issue(id)).toBeNull();
    expect(good(await invoice(id))).toMatchObject({ status: 'ISSUED', number: '2026-000006', total: { cents: 8400 }, dueOn: '2027-01-23' });
    expect(await issue(id)).toMatchObject({ status: 409 });
  });

  it('can go to an insurance first', async () => {
    const id = good(await invoicesOf(PAT, 0)).invoices[0]?.id ?? '';
    await become('alex.kim');
    expect(await submitClaim(id, null, form({ insurer: 'Sample Health', memberNumber: '42' }))).toBeNull();
    expect(await markVoid(id, null, form({ reason: 'Mistake' }))).toMatchObject({ status: 409 });
    const claim = good(await claimsOf(id))[0]?.id ?? '';
    expect(await answerClaim(claim, null, form({ decision: 'ACCEPTED', covered: '90' }))).toMatchObject({ status: 400 });
    expect(await answerClaim(claim, null, form({ decision: 'ACCEPTED', covered: '40' }))).toBeNull();

    expect(good(await invoice(id))).toMatchObject({ covered: { cents: 4000 }, amountDue: { cents: 500 }, status: 'ISSUED' });
    expect(await markVoid(id, null, form({ reason: 'Mistake' }))).toBeNull();
    expect(good(await stuckPayments())).toEqual([]);
  });
});

describe('documents', () => {
  it('open as a PDF that says it is a preview', async () => {
    const { documents } = good(await documentsOf(PAT, 0));
    const report = documents.find(({ type }) => type === 'LAB_REPORT');
    const params = Promise.resolve({ id: report?.id ?? '' });

    const link = await openFile(new Request('http://localhost:3030'), { params });
    expect(link.headers.get('location')).toBe(`http://localhost:3030/preview/documents/${report?.id}`);
    const file = await pdf(new Request('http://localhost:3030'), { params });

    expect(file.headers.get('content-type')).toBe('application/pdf');
    const text = Buffer.from(await file.arrayBuffer()).toString('latin1');
    expect(text.length).toBe(report?.sizeBytes);
    expect(text).toContain('PREVIEW - invented people');
    expect(text).toContain(String.raw`Potassium [Moles/volume] in Serum or Plasma 6.6 mmol/L`);
    // Every PDF reader finds the parts by these numbers
    const table = Number(/startxref\n(\d+)/.exec(text)?.[1]);
    expect(text.slice(table, table + 4)).toBe('xref');
  });

  it('of somebody else do not exist', async () => {
    const id = good(await documentsOf(PAT, 0)).documents[0]?.id ?? '';
    await become('dr.doe');

    expect((await pdf(new Request('http://localhost:3030'), { params: Promise.resolve({ id }) })).status).toBe(404);
  });
});

describe('the chat', () => {
  const roomWith = async (whom: Parameters<typeof openRoom>[0]) => (await redirectOf(openRoom(whom))).replace('/chat/', '');

  it('answers after a moment with a prepared sentence', async () => {
    const room = await roomWith({ practitionerId: DOE });
    expect(good(await roomsOf({ patientId: PAT }))).toMatchObject([{ id: room, name: 'Dr. Jamie Doe', unread: 0 }]);
    const mine = good(await send(room, 'I have a fever', crypto.randomUUID()));
    expect(await newsSince(MORNING)).toMatchObject({ news: [{ destination: `/topic/rooms.${room}`, frame: { kind: 'typing' } }] });

    pass(6);
    const { news: arrived, until } = await newsSince(MORNING);
    expect(arrived).toMatchObject([
      { frame: { kind: 'read', messageId: mine.id } },
      { frame: { kind: 'message', message: { sender: 'PRACTITIONER', body: expect.stringContaining('A prepared answer') } } },
    ]);
    expect((await newsSince(new Date(until))).news, 'told once').toEqual([]);
    expect(good(await history(room)).messages).toHaveLength(5);
  });

  it('leaves both sides to a visitor who plays both', async () => {
    const room = await roomWith({ practitionerId: DOE });
    await send(room, 'Hello', crypto.randomUUID());
    await become('dr.doe');
    await send(room, 'Hello Pat', crypto.randomUUID());

    pass(60);
    const { messages } = good(await history(room));
    expect(messages.slice(0, 2).map(({ body }) => body)).toEqual(expect.arrayContaining(['Hello', 'Hello Pat']));
    await redirectOf(closeRoom(room));
    await become('pat.jones');
    expect(await send(room, 'Wait', crypto.randomUUID())).toMatchObject({ ok: false, problem: { status: 409 } });
  });

  it('keeps a message once, and shows older ones page by page', async () => {
    const room = await roomWith({ practitionerId: DOE });
    const clientId = crypto.randomUUID();
    const once = good(await send(room, 'Hello', clientId));

    expect(good(await send(room, 'Hello', clientId)).id).toBe(once.id);
    const older = good(await history(room, once.id));
    expect(older).toMatchObject({ more: false });
    expect(older.messages).toHaveLength(3);
  });

  it('with the assistant needs a yes first, and then names its sources', async () => {
    const room = await roomWith({ assistant: true });
    expect(await send(room, 'How is my potassium?', crypto.randomUUID())).toMatchObject({ ok: false, problem: { status: 403 } });

    await decideAboutAssistant(null, form({ decision: 'allow' }));
    await send(room, 'How is my potassium?', crypto.randomUUID());
    pass(6);
    const [answer] = good(await history(room)).messages;
    expect(answer).toMatchObject({ sender: 'ASSISTANT', body: expect.stringContaining('6.6 mmol/L') });
    const documents = good(await documentsOf(PAT, 0)).documents.map(({ id }) => id);
    expect(documents).toContain(answer?.citations[0]?.documentId);

    await send(room, 'Who wins the football match?', crypto.randomUUID());
    pass(6);
    expect(good(await history(room)).messages[0]?.body).toContain('can’t find anything');
  });
});

it('tells the doctor of a dangerous lab result by itself', async () => {
  await become('dr.doe');
  const visitId = (await redirectOf(startVisit({ patientId: ELENA }, form({ type: 'AMBULATORY' })))).replace('/visits/', '');
  await orderTest(visitId, form({ code: '24321-2', priority: 'STAT' }));
  expect((await newsSince(MORNING)).news).toEqual([]);

  pass(31);

  expect((await newsSince(MORNING)).news).toMatchObject([{ destination: '/user/queue/alerts', frame: { labOrderId: expect.any(String) } }]);
});

describe('settings', () => {
  it('for messages are kept, and messages in the browser are off', async () => {
    const wishes = form({ email: 'on', quiet: 'on', quietStart: '22:00', quietEnd: '07:00', timeZone: 'Europe/Paris' });

    expect(await savePreferences(null, wishes)).toEqual({ saved: true });
    expect(await pushKey()).toMatchObject({ ok: false, problem: { status: 404 } });
  });
});

describe('an administrator', () => {
  const NEW = { firstName: 'Mina', lastName: 'Sample', birthDate: '1990-02-03', gender: 'FEMALE' };
  beforeEach(() => become('alex.kim'));

  it('registers a patient and looks after the record', async () => {
    const path = await redirectOf(register(null, form(NEW)));
    const id = path.replace('/patients/', '').replace('?new', '');
    expect(await register(null, form(NEW)), 'asks before a second record').toMatchObject({ alike: [{ id }] });

    expect(await change(id, 3, null, form(NEW))).toMatchObject({ problem: { status: 409 } });
    expect(await change(id, 0, null, form({ ...NEW, lastName: 'Example' }))).toMatchObject({ saved: true });
    expect(await setActive(id, false)).toBeNull();
    expect(await setActive(id, false)).toMatchObject({ status: 409 });
    expect(await setActive(id, true)).toBeNull();

    const subject = crypto.randomUUID();
    expect(await linkLogin('PATIENT', id, null, form({ subject }))).toEqual({ linked: true });
    expect(await linkLogin('PATIENT', id, null, form({ subject }))).toMatchObject({ linked: false, problem: { status: 409 } });
  });

  it('records a death, which ends the coming appointments', async () => {
    expect(await recordDeath(PAT, null, form({ dateOfDeath: '2027-01-01' }))).toMatchObject({ recorded: false, problem: { status: 400 } });
    expect(await recordDeath(PAT, null, form({ dateOfDeath: '2026-12-23' }))).toEqual({ recorded: true, problem: null });

    await become('pat.jones');
    expect(good(await nextAppointment(PAT))).toBeNull();
  });

  it('registers a practitioner, who can be booked once there are working hours', async () => {
    const someone = { fullName: 'Dr. Ada Sample', npi: '9000000099', specialty: 'CARDIOLOGY' };
    const id = (await redirectOf(registerPractitioner(null, form(someone)))).replace('/practitioners/', '').replace('?new', '');
    expect(await registerPractitioner(null, form(someone))).toMatchObject({ problem: { status: 409 } });
    expect(await saveContact(id, null, form({ email: 'ada@clinic.example', phone: '' }))).toMatchObject({ saved: true });
    const morning = { day: 'MONDAY', from: '09:00', to: '12:00', slotMinutes: 30 } as const;
    expect(await saveHours(id, [morning, { ...morning, from: '11:00', to: '13:00' }])).toMatchObject({ status: 400 });
    expect(await saveHours(id, [morning])).toBeNull();
    expect(good(await practitioners())).toHaveLength(6);
  });

  it('sees who changed what, in a chain that can be checked', async () => {
    await redirectOf(register(null, form(NEW)));
    const { entries, totalPages } = good(await entriesFor({}, 0, times));
    expect(entries[0]).toMatchObject({ type: 'patient.registered', patientName: 'Mina Sample', source: 'patient-service' });
    expect(entries[0]?.hash).toMatch(/^[\da-f]{64}$/);
    expect(totalPages).toBeGreaterThan(1);
    const dangerous = good(await entriesFor({ patient: PAT, what: 'lab-result.critical', from: '2026-12-01', until: '2026-12-24' }, 0, times));
    expect(dangerous.entries).toHaveLength(1);

    expect(good(await lastCheck())).toBeNull();
    expect(await checkNow()).toBeNull();
    expect(good(await lastCheck())).toMatchObject({ intact: true, lastHash: entries[0]?.hash });
    const file = await exportHistory(new Request('http://localhost:3030'), { params: Promise.resolve({ id: PAT }) });
    expect((await file.text()).split('\r\n')[0]).toBe('position,occurred_at,source,type,subject,actor,hash');
  });
});
