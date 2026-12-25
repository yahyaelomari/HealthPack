import { afterEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith, pageOf } from '../../test/gateway';
import { english } from '../../test/words';
import { prescriptionsOf, stateInWords } from './prescriptions';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));

afterEach(() => gateway?.server.close());

describe("a patient's prescriptions", () => {
  it('come with the names of those who wrote them, each looked up once', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/prescriptions': pageOf(
        [
          { id: 'a', practitionerId: 'p1' },
          { id: 'b', practitionerId: 'p1' },
          { id: 'c', practitionerId: 'gone' },
        ],
        1,
        3,
      ),
      'GET /api/v1/practitioners/p1': { body: { id: 'p1', fullName: 'Dr Lena Moreau' } },
    });

    const answer = await prescriptionsOf('x1', 1);

    expect(answer).toMatchObject({ ok: true, data: { page: 1, totalPages: 3 } });
    expect(answer.ok && answer.data.prescriptions.map((one) => one.practitionerName)).toEqual([
      'Dr Lena Moreau',
      'Dr Lena Moreau',
      null,
    ]);
    expect(gateway.asked()).toHaveLength(3);
    expect(gateway.asked()[0]).toBe('GET /api/v1/prescriptions?patientId=x1&page=1&size=20');
  });

  it('that cannot be reached are a problem to show', async () => {
    gateway = await gatewayWith({});
    expect(await prescriptionsOf('x1', 0)).toMatchObject({ ok: false, problem: { status: 404 } });
  });

  it.each([
    { status: 'ACTIVE', timesDispensed: 0, refillsLeft: 2, words: 'Ready to pick up at the pharmacy' },
    { status: 'ACTIVE', timesDispensed: 1, refillsLeft: 2, words: '2 refills left' },
    { status: 'ACTIVE', timesDispensed: 2, refillsLeft: 1, words: '1 refill left' },
    { status: 'COMPLETED', timesDispensed: 1, refillsLeft: 0, words: 'Handed out, no refills left' },
    { status: 'CANCELLED', timesDispensed: 1, refillsLeft: 0, words: 'Cancelled' },
  ] as const)('say "$words"', ({ words, ...state }) => {
    expect(stateInWords(state, english)).toBe(words);
  });
});
