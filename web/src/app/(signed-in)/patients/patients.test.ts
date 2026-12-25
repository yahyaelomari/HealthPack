import { afterEach, describe, expect, it, vi } from 'vitest';
import { EMPTY, requestOf, valuesIn, valuesOf } from '@/lib/patient-form';
import { gatewayWith, pageOf, redirectOf } from '../../../../test/gateway';
import { change, recordDeath, register, setActive } from './actions';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));
vi.mock('next/cache', () => ({ revalidatePath: vi.fn() }));
afterEach(() => gateway?.server.close());

const PAT = { ...EMPTY, firstName: 'Pat', lastName: 'Jones', birthDate: '1984-05-17' };
const PERSON = { firstName: 'Pat', lastName: 'Jones', birthDate: '1984-05-17', gender: 'UNKNOWN' };

function form(values: Record<string, string>) {
  const data = new FormData();
  Object.entries(values).forEach(([name, value]) => data.set(name, value));
  return data;
}
const bodies = () => gateway.server.received.filter(({ body }) => body !== '').map(({ body }) => JSON.parse(body));

describe('the form', () => {
  it('sends what was filled in and leaves out the rest', () => {
    expect(requestOf(PAT)).toEqual({ ...PERSON, contact: {} });
    expect(requestOf({ ...PAT, email: 'pat@example.com', city: 'Rabat', countryCode: 'MA' }).contact).toEqual({
      email: 'pat@example.com',
      address: { city: 'Rabat', countryCode: 'MA' },
    });
  });

  it('shows a patient as they were saved, and gives the same back', () => {
    const contact = { email: null, phone: '+1 555 0101', address: { line1: '7 Example Street', line2: null, city: 'Rabat' } };
    const values = valuesOf({ ...PERSON, contact } as unknown as Parameters<typeof valuesOf>[0]);

    expect(values).toEqual({ ...PAT, phone: '+1 555 0101', line1: '7 Example Street', city: 'Rabat' });
    expect(valuesIn(form(values))).toEqual(values);
  });
});

describe('registering', () => {
  it('opens the new record', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/patients': pageOf([]),
      'POST /api/v1/patients': { status: 201, body: { id: 'x9' } },
    });

    expect(await redirectOf(register(null, form({ ...PAT, firstName: '  Pat ' })))).toBe('/patients/x9?new');
    expect(gateway.asked()[0]).toBe('GET /api/v1/patients?lastName=Jones&birthDate=1984-05-17&size=5');
    expect(bodies()).toEqual([{ ...PERSON, contact: {} }]);
  });

  it('first asks whether it is somebody who is there already, once for each person', async () => {
    const twin = { id: 'x1', fullName: 'Pat Jones', mrn: 'P-1' };
    gateway = await gatewayWith({
      'GET /api/v1/patients': pageOf([twin]),
      'POST /api/v1/patients': { status: 201, body: { id: 'x9' } },
    });

    const first = await register(null, form(PAT));
    expect(first).toMatchObject({ values: PAT, alike: [twin] });
    expect(bodies()).toEqual([]);

    const other = await register(first, form({ ...PAT, birthDate: '1984-05-18' }));
    expect(other.alike).toEqual([twin]);
    expect(bodies()).toEqual([]);

    expect(await redirectOf(register(first, form(PAT)))).toBe('/patients/x9?new');
  });

  it('looks again after a lost answer, because the record may have been made', async () => {
    const made: object[] = [];
    gateway = await gatewayWith({
      'GET /api/v1/patients': () => pageOf(made),
      'POST /api/v1/patients': () => {
        made.push({ id: 'x9', fullName: 'Pat Jones', mrn: 'P-9' });
        return { status: 503 };
      },
    });

    const lost = await register(null, form(PAT));
    expect(lost).toMatchObject({ values: PAT, problem: { status: 503 } });

    expect(await register(lost, form(PAT))).toMatchObject({ alike: made });
    expect(made).toHaveLength(1);
  });

  it('keeps what was typed when the service refuses, or can not be asked', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/patients': pageOf([]),
      'POST /api/v1/patients': { status: 400, body: { detail: 'phone: not a number' } },
    });
    expect(await register(null, form(PAT))).toMatchObject({
      values: PAT,
      problem: { detail: 'Please check the field “Phone”.', original: 'phone: not a number' },
    });
    await gateway.server.close();

    gateway = await gatewayWith({ 'GET /api/v1/patients': { status: 503 } });
    expect(await register(null, form(PAT))).toMatchObject({ values: PAT, problem: { status: 503 } });
    expect(bodies()).toEqual([]);
  });
});

describe('changing details', () => {
  it('names the version that was seen', async () => {
    gateway = await gatewayWith({ 'PUT /api/v1/patients/x1': { body: { id: 'x1' } } });

    expect(await change('x1', 4, null, form(PAT))).toEqual({ values: PAT, saved: true });
    expect(gateway.server.received[0]?.headers['if-match']).toBe('4');
  });

  it('says so when a colleague was faster', async () => {
    gateway = await gatewayWith({ 'PUT /api/v1/patients/x1': { status: 409, body: { detail: 'changed meanwhile' } } });

    expect(await change('x1', 4, null, form(PAT))).toMatchObject({ values: PAT, problem: { detail: 'changed meanwhile' } });
  });
});

describe('the record itself', () => {
  it('is closed and opened again', async () => {
    gateway = await gatewayWith({
      'POST /api/v1/patients/x1/deactivate': { body: { id: 'x1' } },
      'POST /api/v1/patients/x1/reactivate': { status: 409, body: { detail: 'only an inactive patient can be reactivated' } },
    });

    expect(await setActive('x1', false)).toBeNull();
    expect(await setActive('x1', true)).toMatchObject({ detail: 'Only a closed record can be opened again.' });
    expect(gateway.asked()).toEqual(['POST /api/v1/patients/x1/deactivate', 'POST /api/v1/patients/x1/reactivate']);
  });

  it('takes the day somebody died, and says when the service refuses it', async () => {
    gateway = await gatewayWith({
      'POST /api/v1/patients/x1/record-death': (body) =>
        body.includes('1900') ? { status: 400, body: { detail: 'before the birth' } } : { body: { id: 'x1' } },
    });

    expect(await recordDeath('x1', null, form({ dateOfDeath: '2026-12-20' }))).toEqual({ recorded: true, problem: null });
    expect(await recordDeath('x1', null, form({ dateOfDeath: '1900-01-01' }))).toMatchObject({
      recorded: false,
      problem: { detail: 'before the birth' },
    });
    expect(bodies()).toEqual([{ dateOfDeath: '2026-12-20' }, { dateOfDeath: '1900-01-01' }]);
  });
});
