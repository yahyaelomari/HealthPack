import { afterEach, describe, expect, it, vi } from 'vitest';
import { EMPTY, requestOf, valuesIn, valuesOf } from '@/lib/patient-form';
import { gatewayWith, pageOf, redirectOf } from '../../../../test/gateway';
import { change, register } from './actions';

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

  it('keeps what was typed when the service refuses, or can not be asked', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/patients': pageOf([]),
      'POST /api/v1/patients': { status: 400, body: { detail: 'phone: not a number' } },
    });
    expect(await register(null, form(PAT))).toMatchObject({ values: PAT, problem: { detail: 'phone: not a number' } });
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
