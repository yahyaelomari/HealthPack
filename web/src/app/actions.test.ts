import { revalidatePath } from 'next/cache';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith, me, pageOf, redirectOf } from '../../test/gateway';
import { cancel, move } from './(signed-in)/appointments/actions';
import { book, hold, release } from './(signed-in)/book/actions';
import { GET as openFile } from './(signed-in)/documents/[id]/file/route';
import { forgetBrowser, pushKey, rememberBrowser, savePreferences } from './(signed-in)/messages/actions';
import { searchPatients } from './(signed-in)/patient-search-action';
import { handOut, openPrescriptions } from './(signed-in)/pharmacy-actions';
import { takeStep } from './(signed-in)/visit-steps';

type Gateway = Awaited<ReturnType<typeof gatewayWith>>;
let gateway: Gateway;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));
vi.mock('next/cache', () => ({ revalidatePath: vi.fn() }));

const SLOT = { start: '2026-12-24T08:00:00Z', end: '2026-12-24T08:30:00Z' };
const TAKEN = { status: 409, body: { detail: 'That slot was just taken' } };
const ME = 'GET /api/v1/identity/me';

function form(values: Record<string, string>) {
  const data = new FormData();
  Object.entries(values).forEach(([name, value]) => data.set(name, value));
  return data;
}

const bodyOf = (line: string) => {
  const found = gateway.server.received.find(({ method, url }) => `${method} ${url}` === line);
  return found && JSON.parse(found.body);
};

beforeEach(() => {
  vi.mocked(revalidatePath).mockReset();
});
afterEach(() => gateway.server.close());

describe('booking', () => {
  it('keeps a slot and gives it back', async () => {
    gateway = await gatewayWith({
      'POST /api/v1/slots/hold': { body: { practitionerId: 'p1', expiresAt: '2026-12-23T12:05:00Z' } },
      'POST /api/v1/slots/release': { status: 204 },
    });

    expect(await hold('p1', SLOT)).toEqual({ ok: true, data: { expiresAt: '2026-12-23T12:05:00Z' } });
    await release('p1', SLOT);

    const slot = { practitionerId: 'p1', slotStart: SLOT.start, slotEnd: SLOT.end };
    expect(bodyOf('POST /api/v1/slots/hold')).toEqual(slot);
    expect(bodyOf('POST /api/v1/slots/release')).toEqual(slot);
  });

  it('is always for the person who is logged in, whatever the form says', async () => {
    gateway = await gatewayWith({ [ME]: me(), 'POST /api/v1/appointments': { status: 201, body: { id: 'a1' } } });

    const to = await redirectOf(book('p1', SLOT, form({ reason: '  A cough ', patientId: 'someone-else' })));

    expect(to).toBe('/appointments/a1?new');
    expect(bodyOf('POST /api/v1/appointments')).toEqual({
      practitionerId: 'p1',
      patientId: 'x1',
      slotStart: SLOT.start,
      slotEnd: SLOT.end,
      reason: 'A cough',
    });
    expect(revalidatePath).toHaveBeenCalledWith('/', 'layout');
  });

  it('leaves an empty reason out, and tells when the slot is gone', async () => {
    gateway = await gatewayWith({ [ME]: me(), 'POST /api/v1/appointments': TAKEN });

    expect(await book('p1', SLOT, form({ reason: ' ' }))).toMatchObject({ detail: 'That slot was just taken' });
    expect(bodyOf('POST /api/v1/appointments')).not.toHaveProperty('reason');
    expect(revalidatePath).not.toHaveBeenCalled();
  });

  it('needs a login that is linked to a patient', async () => {
    gateway = await gatewayWith({ [ME]: me({ patientId: null }) });

    expect(await book('p1', SLOT, form({}))).toMatchObject({ status: 403 });
    expect(gateway.asked()).toEqual([ME]);
  });
});

describe('changing an appointment', () => {
  it('moves it, if it is still as the page showed it', async () => {
    gateway = await gatewayWith({ 'PUT /api/v1/appointments/a1/reschedule': { body: { id: 'a1' } } });

    expect(await redirectOf(move('a1', 3, 'p1', SLOT))).toBe('/appointments/a1?moved');
    expect(gateway.server.received[0]?.headers['if-match']).toBe('3');
    expect(bodyOf('PUT /api/v1/appointments/a1/reschedule')).toEqual({ slotStart: SLOT.start, slotEnd: SLOT.end });
  });

  it('cancels it with the reason', async () => {
    gateway = await gatewayWith({ 'POST /api/v1/appointments/a1/cancel': { body: { id: 'a1' } } });

    expect(await redirectOf(cancel('a1', null, form({ reason: 'Ill ' })))).toBe('/appointments/a1?cancelled');
    expect(bodyOf('POST /api/v1/appointments/a1/cancel')).toEqual({ reason: 'Ill' });
  });

  it("stays on the page with the service's words when it refuses", async () => {
    gateway = await gatewayWith({
      'PUT /api/v1/appointments/a1/reschedule': TAKEN,
      'POST /api/v1/appointments/a1/cancel': { status: 409, body: { detail: 'Already cancelled' } },
    });

    expect(await move('a1', 3, 'p1', SLOT)).toMatchObject({ status: 409 });
    expect(await cancel('a1', null, form({ reason: 'x' }))).toMatchObject({ detail: 'Already cancelled' });
  });
});

describe('opening a document', () => {
  const open = (id: string) => openFile(new Request('http://x'), { params: Promise.resolve({ id }) });

  it('follows a fresh link, which nothing may keep', async () => {
    const url = 'https://files.example/d1?signature=abc';
    gateway = await gatewayWith({
      'POST /api/v1/documents/d1/link': { body: { url, expiresAt: '2026-12-23T12:05:00Z' } },
    });

    const response = await open('d1');

    expect(response.headers.get('location')).toBe(url);
    expect(response.headers.get('cache-control')).toBe('no-store');
  });

  it("goes back to the list when there is none, or it isn't theirs", async () => {
    gateway = await gatewayWith({});

    expect((await open('d2')).headers.get('location')).toBe('http://localhost:3030/documents?problem');
  });
});

describe('choosing messages', () => {
  const PREFERENCES = 'PUT /api/v1/notifications/preferences/x1';

  it('saves what is ticked, and quiet hours only when they are wanted', async () => {
    gateway = await gatewayWith({ [ME]: me(), [PREFERENCES]: { body: {} } });
    const times = { timeZone: 'Europe/Paris', quietStart: '22:00', quietEnd: '07:00' };

    expect(await savePreferences(null, form({ ...times, email: 'on', quiet: 'on' }))).toEqual({ saved: true });
    expect(bodyOf(PREFERENCES)).toEqual({ emailEnabled: true, smsEnabled: false, ...times });

    gateway.server.received.length = 0;
    await savePreferences(null, form({ ...times, sms: 'on' }));
    expect(bodyOf(PREFERENCES)).toEqual({ emailEnabled: false, smsEnabled: true, timeZone: 'Europe/Paris' });
  });

  it('says what was wrong', async () => {
    gateway = await gatewayWith({ [ME]: me(), [PREFERENCES]: { status: 400, body: { detail: 'no such zone' } } });

    expect(await savePreferences(null, form({ timeZone: 'x' }))).toMatchObject({
      saved: false,
      problem: { detail: 'no such zone' },
    });
  });

  it('remembers a browser, and forgets it by the ID the service gave it', async () => {
    const address = { endpoint: 'https://push.example/1', keys: { p256dh: 'k', auth: 'a' } };
    gateway = await gatewayWith({
      [ME]: me(),
      'GET /api/v1/push-subscriptions/key': { body: { publicKey: 'public' } },
      'POST /api/v1/push-subscriptions': { status: 201, body: { id: 's1' } },
      'DELETE /api/v1/push-subscriptions/s1': { status: 204 },
    });

    expect(await pushKey()).toEqual({ ok: true, data: 'public' });
    expect(await rememberBrowser(address)).toEqual({ ok: true, data: 's1' });
    expect(bodyOf('POST /api/v1/push-subscriptions')).toEqual({ patientId: 'x1', ...address });
    expect(await forgetBrowser(address)).toBeNull();
    expect(gateway.asked().at(-1)).toBe('DELETE /api/v1/push-subscriptions/s1');
  });
});

describe('finding a patient', () => {
  it('sends the name to the gateway and gives back a short list', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/patients': pageOf([{ id: 'x1', fullName: 'Iris Novak' }]) });
    vi.stubEnv('CLINIC_TIME_ZONE', 'Pacific/Kiritimati');
    vi.useFakeTimers({ toFake: ['Date'], now: Date.parse('2026-12-24T12:00:00Z') });

    expect(await searchPatients(null, form({ lastName: ' Novák & co ' }))).toEqual({
      ok: true,
      // It is tomorrow there already
      data: { patients: [{ id: 'x1', fullName: 'Iris Novak' }], total: 1, today: '2026-12-25' },
      asked: 'Novák & co',
    });
    vi.useRealTimers();
    expect(new URLSearchParams(gateway.asked()[0]?.split('?')[1]).get('lastName')).toBe('Novák & co');
  });
});

describe("the steps of a practitioner's day", () => {
  it('confirm and finish an appointment, or say why not', async () => {
    gateway = await gatewayWith({
      'POST /api/v1/appointments/a1/confirm': { body: { id: 'a1' } },
      'POST /api/v1/appointments/a1/complete': { status: 409, body: { detail: 'Not confirmed yet' } },
    });

    expect(await takeStep('a1', 'confirm')).toBeNull();
    expect(revalidatePath).toHaveBeenCalledWith('/today');
    expect(await takeStep('a1', 'complete')).toMatchObject({ detail: 'Not confirmed yet' });
  });
});

describe('the counter of the pharmacy', () => {
  it('asks for what can be handed out now, and who wrote it', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/prescriptions': pageOf([
        { id: 'r1', practitionerId: 'p1' },
        { id: 'r2', practitionerId: 'gone' },
      ]),
      'GET /api/v1/practitioners/p1': { body: { id: 'p1', fullName: 'Dr Lena Moreau' } },
      'GET /api/v1/practitioners/gone': { status: 404 },
    });

    expect(await openPrescriptions('x1')).toEqual({
      ok: true,
      data: [
        { id: 'r1', practitionerId: 'p1', practitionerName: 'Dr Lena Moreau' },
        { id: 'r2', practitionerId: 'gone', practitionerName: null },
      ],
    });
    expect(gateway.asked()[0]).toBe(
      'GET /api/v1/prescriptions?patientId=x1&status=ACTIVE&size=100&sort=issuedAt&sort=id',
    );
  });

  it('hands out the version that the pharmacist saw, with the key of this try', async () => {
    gateway = await gatewayWith({ 'POST /api/v1/prescriptions/r1/dispense': { body: { id: 'd1' } } });

    expect(await handOut('r1', 4, 'key-1')).toBeNull();
    expect(gateway.server.received[0]?.headers['idempotency-key']).toBe('key-1');
    expect(bodyOf('POST /api/v1/prescriptions/r1/dispense')).toEqual({ version: 4 });
  });

  it('says why it was refused', async () => {
    gateway = await gatewayWith({
      'POST /api/v1/prescriptions/r1/dispense': { status: 409, body: { detail: 'It changed' } },
    });
    expect(await handOut('r1', 4, 'key-1')).toMatchObject({ status: 409, detail: 'It changed' });
  });
});
