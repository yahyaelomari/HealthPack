// @vitest-environment jsdom
import { createTranslator } from 'use-intl/core';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { LOCALE } from '@/words/languages';
import { WORDS, type Words } from '@/words/words';
import { gatewayWith, me, pageOf, patientsNamed } from '../../../../test/gateway';
import { renderPage, screen, within } from '../../../../test/react';
import AuditLog from './page';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));
vi.mock('next/cache', () => ({ revalidatePath: vi.fn() }));
afterEach(() => gateway.server.close());

const PATIENT = '11111111-1111-4111-8111-111111111111';
const LOGIN = '22222222-2222-4222-8222-2222222abcde';
const OWN = '33333333-3333-4333-8333-333333333333';

const entry = (position: number, type: string, over: object = {}) => ({
  id: `e${position}`,
  position,
  type,
  occurredAt: '2026-12-23T13:15:00Z',
  actor: LOGIN,
  patientId: PATIENT,
  ...over,
});

const answers = (entries: object[], over: object = {}) => ({
  'GET /api/v1/identity/me': me({ subject: OWN, roles: ['ADMIN'], patientId: null }),
  'GET /api/v1/audit/entries': pageOf(entries, 0, 2),
  'GET /api/v1/audit/verification': {
    body: { intact: true, entries: 76, brokenAt: null, problem: null, checkedAt: '2026-12-24T08:58:00Z' },
  },
  'POST /graphql': patientsNamed({ [PATIENT]: 'Pat Jones' }),
  ...over,
});

const open = (query: Record<string, string> = {}) =>
  renderPage(AuditLog({ params: Promise.resolve({}), searchParams: Promise.resolve(query) }));

describe('the audit log', () => {
  it('says what happened to whom, and who did it', async () => {
    gateway = await gatewayWith(
      answers([
        entry(4, 'lab-result.critical', { actor: null }),
        entry(3, 'prescription.issued'),
        entry(2, 'practitioner.registered', { actor: OWN, patientId: null }),
        entry(1, 'robot.waved'),
      ]),
    );
    await open();

    const [critical, issued, registered, unknown] = within(
      screen.getByRole('list', { name: 'Entries, newest first' }),
    ).getAllByRole('listitem');
    expect(critical).toHaveTextContent(/Dangerous lab value reported.*Pat Jones.*Automatic.*23 Dec 2026, 13:15/);
    expect(issued).toHaveTextContent(/Drug prescribed.*Login 222abcde/);
    expect(within(issued as HTMLElement).getByRole('link', { name: 'Login 222abcde' })).toHaveAttribute('title', LOGIN);
    expect(within(issued as HTMLElement).getByRole('link', { name: 'Pat Jones' })).toHaveAttribute(
      'href',
      `/audit?patient=${PATIENT}`,
    );
    expect(registered).toHaveTextContent(/Practitioner registered.*Not about a patient.*You/);
    expect(unknown?.querySelector('code')).toHaveTextContent('robot.waved');
    expect(screen.getByRole('region', { name: 'Is the log complete?' })).toHaveTextContent(/76 entries checked on .*24 December at 8:58/);
    expect(screen.getByRole('link', { name: 'Next page' })).toHaveAttribute('href', '/audit?page=2');
  });

  it('can show one patient alone, whose history is also a file', async () => {
    gateway = await gatewayWith(answers([entry(1, 'patient.registered')]));
    await open({ patient: PATIENT, login: LOGIN, problem: '' });

    expect(screen.getByText('Only the records of', { exact: false })).toHaveTextContent('Only the records of Pat Jones');
    expect(screen.getByRole('link', { name: 'Download the whole history' })).toHaveAttribute(
      'href',
      `/audit/patients/${PATIENT}/export`,
    );
    expect(screen.getByRole('link', { name: 'Show every patient' })).toHaveAttribute('href', `/audit?login=${LOGIN}`);
    expect(screen.getByText('Only what the login', { exact: false })).toHaveTextContent('Only what the login 222abcde did');
    expect(screen.getByRole('link', { name: 'Show every login' })).toHaveAttribute('href', `/audit?patient=${PATIENT}`);
    expect(screen.getByRole('alert')).toHaveTextContent('The file can’t be made right now. Please try again.');
  });

  it('joins only entries that follow each other in the chain', async () => {
    gateway = await gatewayWith(answers([entry(9, 'encounter.finished'), entry(8, 'encounter.started'), entry(3, 'patient.registered')]));
    await open({ patient: PATIENT });

    const joined = screen.getAllByRole('listitem').map((one) => one.dataset.chained);
    expect(joined).toEqual(['true', 'false', 'false']);
  });

  it('finds one kind of fact between two days', async () => {
    gateway = await gatewayWith(answers([]));
    await open({ what: 'consent.granted', from: '2026-12-01', until: '2026-12-02' });

    expect(screen.getByLabelText('What')).toHaveValue('consent.granted');
    expect(screen.getByLabelText('From')).toHaveValue('2026-12-01');
    expect(screen.getByLabelText('Until')).toHaveValue('2026-12-02');
    expect(screen.getByText('Nothing happened that fits.')).toBeInTheDocument();
  });

  it('never takes a log that nobody checked for a whole one', async () => {
    gateway = await gatewayWith(answers([], { 'GET /api/v1/audit/verification': { status: 404 } }));
    const { unmount } = await open();
    expect(screen.getByRole('region')).toHaveTextContent('The log hasn’t been checked yet');
    unmount();
    await gateway.server.close();

    gateway = await gatewayWith(answers([], { 'GET /api/v1/audit/verification': { status: 503 } }));
    await open();
    expect(screen.queryByRole('region')).not.toBeInTheDocument();
    expect(screen.getByRole('alert')).toHaveTextContent('does not answer right now');
  });

  it('says so when the log can’t be read', async () => {
    gateway = await gatewayWith(answers([], { 'GET /api/v1/audit/entries': { status: 503 } }));
    await open();

    expect(screen.getByRole('heading', { level: 1, name: 'Audit log' })).toBeInTheDocument();
    expect(screen.getByRole('alert')).toBeInTheDocument();
    expect(screen.queryByRole('list')).not.toBeInTheDocument();
  });
});

it('counts the entries in Arabic as Arabic does', () => {
  const t = createTranslator<Words>({ locale: LOCALE.ar, messages: WORDS.ar });

  expect(t('office.audit.chain.checked', { count: 2, when: 'أمس' })).toBe('فُحص قيدان، أمس.');
  expect(t('office.audit.chain.checked', { count: 5, when: 'أمس' })).toBe('فُحصت 5 قيود، أمس.');
  expect(t('office.audit.chain.checked', { count: 76, when: 'أمس' })).toBe('فُحص 76 قيداً، أمس.');
});
