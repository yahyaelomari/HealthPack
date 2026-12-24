import { afterEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith, me, redirectOf } from '../../../test/gateway';
import Start from './page';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));
afterEach(() => gateway.server.close());

const staff = (role: string, over: object = {}) => ({ roles: [role], patientId: null, ...over });

describe('the start page', () => {
  it.each([
    ['a patient', {}, '/home'],
    ['a practitioner', staff('PRACTITIONER', { practitionerId: 'p1' }), '/today'],
    ['a pharmacist', staff('PHARMACIST'), '/counter'],
    ['an administrator', staff('ADMIN'), '/patients'],
    ['a practitioner who is a patient too', { roles: ['PATIENT', 'PRACTITIONER'], practitionerId: 'p1' }, '/today'],
    ['a pharmacist who is a patient too', { roles: ['PATIENT', 'PHARMACIST'] }, '/counter'],
    ['a practitioner whose login is only connected as a patient', { roles: ['PATIENT', 'PRACTITIONER'] }, '/home'],
  ])('leads %s to their own', async (_, who, page) => {
    gateway = await gatewayWith({ 'GET /api/v1/identity/me': me(who) });

    expect(await redirectOf(Start())).toBe(page);
  });

  it('explains it to somebody whose login is not connected yet', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/identity/me': me({ patientId: null }) });

    expect((await Start()).props).toEqual({ roles: ['PATIENT'] });
  });
});
