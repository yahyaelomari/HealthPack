// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import type { Language } from '@/words/languages';
import { gatewayWith, pageOf, patientsNamed } from '../../../../test/gateway';
import { renderPage, screen } from '../../../../test/react';
import Laboratory from './page';

const reader = vi.hoisted(() => ({ language: 'en' as Language }));
vi.mock('@/lib/language', () => ({ language: async () => reader.language }));
let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));

const WAITING = 'GET /api/v1/lab-orders/waiting';
const test = (id: string, over: object = {}) => ({
  id,
  patientId: 'x1',
  code: '24321-2',
  display: 'Basic metabolic 2000 panel - Serum or Plasma',
  priority: 'ROUTINE',
  orderedAt: '2026-12-22T10:00:00Z',
  ...over,
});

async function show(routes: Parameters<typeof gatewayWith>[0], page?: string) {
  gateway = await gatewayWith({ 'POST /graphql': patientsNamed({ x1: 'Pat Jones', x2: 'Elena Petrova' }), ...routes });
  await renderPage(Laboratory({ params: Promise.resolve({}), searchParams: Promise.resolve(page ? { page } : {}) }));
}

beforeEach(() => {
  reader.language = 'en';
  vi.useFakeTimers({ toFake: ['Date'], now: Date.parse('2026-12-24T09:59:00Z') });
});
afterEach(async () => {
  vi.useRealTimers();
  await gateway.server.close();
});

it('lists the tests of every patient as the service sorted them, and leads to the record', async () => {
  await show({
    [WAITING]: pageOf([
      test('o1', { patientId: 'x2', priority: 'STAT', orderedAt: '2026-12-24T09:30:00Z' }),
      test('o2', { priority: 'URGENT', orderedAt: '2026-12-24T07:30:00Z' }),
      test('o3'),
    ]),
  });

  const [first, second, third] = screen.getAllByRole('listitem');
  expect(first).toHaveTextContent(/^Elena Petrova: Basic metabolic panel.*Waiting for less than an hour.*At once$/);
  expect(second).toHaveTextContent(/^Pat Jones: .*Ordered Thursday 24 December at .*Waiting for 2 hours.*Urgent, today$/);
  expect(third).toHaveTextContent(/^Pat Jones: .*Ordered Tuesday 22 December at .*Waiting for 1 day.*Routine$/);
  const leadTo = screen.getAllByRole('link').map((link) => link.getAttribute('href'));
  expect(leadTo).toEqual(['/records/x2', '/records/x1', '/records/x1']);
  expect(screen.queryByRole('button')).not.toBeInTheDocument();
});

it('keeps a test whose patient can’t be named', async () => {
  await show({ [WAITING]: pageOf([test('o1')]), 'POST /graphql': { status: 503 } });

  expect(screen.getByRole('listitem')).toHaveTextContent(/^The name can’t be shown right now: Basic metabolic panel/);
  expect(screen.getByRole('link')).toHaveAttribute('href', '/records/x1');
});

it('is read page by page', async () => {
  await show({ [WAITING]: pageOf([test('o21')], 1, 3) }, '2');

  expect(gateway.asked()[0]).toBe('GET /api/v1/lab-orders/waiting?page=1&size=20');
  const pages = screen.getByRole('navigation', { name: 'Pages' });
  expect(pages).toHaveTextContent('Page 2 of 3');
  const leadTo = [...pages.querySelectorAll('a')].map((link) => link.getAttribute('href'));
  expect(leadTo).toEqual(['/laboratory?page=1', '/laboratory?page=3']);
});

it('says so when nothing waits', async () => {
  await show({ [WAITING]: pageOf([], 0, 0) });

  expect(screen.getByText('Nothing is waiting. Every test has its result.')).toBeInTheDocument();
  expect(screen.queryByRole('list')).not.toBeInTheDocument();
});

it('never says that nothing waits when lab-service doesn’t answer', async () => {
  await show({ [WAITING]: { status: 503 } });

  expect(screen.getByRole('alert')).toBeInTheDocument();
  expect(screen.queryByText(/Nothing is waiting/)).not.toBeInTheDocument();
});

it('counts the days as Arabic does', async () => {
  reader.language = 'ar';
  const daysAgo = (days: number) => ({ orderedAt: new Date(Date.now() - days * 86_400_000).toISOString() });
  await show({ [WAITING]: pageOf([1, 2, 3, 11].map((days) => test(`o${days}`, daysAgo(days)))) });

  const [one, two, few, many] = screen.getAllByRole('listitem').map((row) => row.textContent);
  expect(one).toContain('في الانتظار منذ يوم');
  expect(two).toContain('في الانتظار منذ يومين');
  expect(few).toContain('في الانتظار منذ 3 أيام');
  expect(many).toContain('في الانتظار منذ 11 يوماً');
  expect(one).toMatch(/^Pat Jones: الفحص الأيضي الأساسي/);
});
