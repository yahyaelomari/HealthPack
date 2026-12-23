import { afterEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith, redirectOf } from '../../../../test/gateway';
import { linkLogin } from '../link-login-action';
import { register, saveContact, saveHours } from './actions';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));
vi.mock('next/cache', () => ({ revalidatePath: vi.fn() }));
afterEach(() => gateway.server.close());

function form(values: Record<string, string>) {
  const data = new FormData();
  Object.entries(values).forEach(([name, value]) => data.set(name, value));
  return data;
}
const bodies = () => gateway.server.received.map(({ body }) => JSON.parse(body));
const LENA = { fullName: 'Dr Lena Moreau', npi: '1234567890', specialty: 'CARDIOLOGY' };

describe('a practitioner', () => {
  it('is registered, and their page opens', async () => {
    gateway = await gatewayWith({ 'POST /api/v1/practitioners': { status: 201, body: { id: 'p9' } } });

    expect(await redirectOf(register(null, form({ ...LENA, more: 'x' })))).toBe('/practitioners/p9?new');
    expect(bodies()).toEqual([LENA]);
  });

  it('is not registered twice, and nothing has to be typed again', async () => {
    gateway = await gatewayWith({ 'POST /api/v1/practitioners': { status: 409, body: { detail: 'number is taken' } } });

    expect(await register(null, form(LENA))).toMatchObject({ values: LENA, problem: { detail: 'number is taken' } });
  });

  it('can be reached by email, and by phone when there is one', async () => {
    gateway = await gatewayWith({ 'PUT /api/v1/practitioners/p1/contact': { body: {} } });

    expect(await saveContact('p1', null, form({ email: 'lena@example.com', phone: '' }))).toMatchObject({ saved: true });
    await saveContact('p1', null, form({ email: 'lena@example.com', phone: '+212 600 000000' }));

    expect(bodies()).toEqual([
      { email: 'lena@example.com', phone: null },
      { email: 'lena@example.com', phone: '+212 600 000000' },
    ]);
  });

  it('has a week of working hours, which is replaced as a whole', async () => {
    const hours = [{ day: 'MONDAY' as const, from: '09:00', to: '12:00', slotMinutes: 30 }];
    gateway = await gatewayWith({ 'PUT /api/v1/practitioners/p1/availability': { body: hours } });
    expect(await saveHours('p1', hours)).toBeNull();
    expect(bodies()).toEqual([{ hours }]);
    await gateway.server.close();

    gateway = await gatewayWith({ 'PUT /api/v1/practitioners/p1/availability': { status: 409, body: { detail: 'overlap' } } });
    expect(await saveHours('p1', hours)).toMatchObject({ detail: 'overlap' });
  });
});

describe('a login', () => {
  it('is linked to a person, or the service says why not', async () => {
    gateway = await gatewayWith({ 'POST /api/v1/identity/links': { status: 201, body: { id: 'l1' } } });
    expect(await linkLogin('PATIENT', 'x1', null, form({ subject: ' s1 ' }))).toEqual({ linked: true });
    expect(bodies()).toEqual([{ subject: 's1', type: 'PATIENT', targetId: 'x1' }]);
    await gateway.server.close();

    gateway = await gatewayWith({ 'POST /api/v1/identity/links': { status: 409, body: { detail: 'linked already' } } });
    expect(await linkLogin('PATIENT', 'x1', null, form({ subject: 's1' }))).toMatchObject({
      linked: false,
      problem: { detail: 'linked already' },
    });
  });
});
