// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith } from '../../../../../test/gateway';
import { renderPage, screen } from '../../../../../test/react';
import { GET } from './fhir/route';
import PatientDetails from './page';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));
vi.mock('next/cache', () => ({ revalidatePath: vi.fn() }));
afterEach(() => gateway.server.close());

const PAT = {
  id: 'x1',
  mrn: 'P-1',
  firstName: 'Pat',
  lastName: 'Jones',
  fullName: 'Pat Jones',
  birthDate: '1984-05-17',
  gender: 'OTHER',
  status: 'ACTIVE',
  contact: { email: 'pat@example.com', phone: null, address: null },
  version: 3,
};

const open = (query: Record<string, string> = {}) =>
  renderPage(PatientDetails({ params: Promise.resolve({ id: 'x1' }), searchParams: Promise.resolve(query) }));

describe('the page of a patient', () => {
  it('says who it is, and leads to the history and the file', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/patients/x1': { body: PAT },
      'GET /api/v1/identity/links': { body: [] },
    });
    await open({ new: '' });

    expect(screen.getByRole('heading', { level: 1, name: 'Pat Jones' })).toBeInTheDocument();
    expect(screen.getByText('Registered. Record P-1. Active')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'What happened' })).toHaveAttribute('href', '/audit?patient=x1');
    expect(screen.getByRole('link', { name: 'FHIR file' })).toHaveAttribute('href', '/patients/x1/fhir');
    expect(screen.getByLabelText('Email')).toHaveValue('pat@example.com');
    expect(screen.getByRole('region', { name: 'Close the record' })).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('offers no closing for somebody who died, and says when the file could not be made', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/patients/x1': { body: { ...PAT, status: 'DECEASED' } },
      'GET /api/v1/identity/links': { body: [] },
    });
    await open({ problem: '' });

    expect(screen.getByText('Record P-1. Deceased')).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: /the record/ })).not.toBeInTheDocument();
    expect(screen.getByRole('alert')).toHaveTextContent('The file can’t be made right now');
  });

  it('says why there is nobody to show', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/patients/x1': { status: 503 } });
    await open();

    expect(screen.getByRole('alert')).toHaveTextContent('does not answer right now');
    expect(screen.getByRole('link', { name: 'Patients' })).toHaveAttribute('href', '/patients');
  });
});

describe('a patient as a FHIR file', () => {
  const download = (id: string) => GET(new Request('http://x'), { params: Promise.resolve({ id }) });

  it('is passed on as it comes, and never kept in a cache', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/patients/x-1/fhir': { body: { resourceType: 'Patient' } } });

    const response = await download('x-1');

    expect(await response.json()).toEqual({ resourceType: 'Patient' });
    expect(response.headers.get('Content-Type')).toBe('application/fhir+json; charset=utf-8');
    expect(response.headers.get('Content-Disposition')).toBe('attachment; filename="healthpack-patient-x-1.json"');
    expect(response.headers.get('Cache-Control')).toBe('no-store');
  });

  it('leads back to the page when it can not be made', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/patients/x1/fhir': { status: 503 } });

    const response = await download('x1');

    expect(response.status).toBe(307);
    const back = new URL(response.headers.get('Location') ?? '');
    expect(back.pathname + back.search).toBe('/patients/x1?problem');
  });

  it('never takes a file name from the address', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/patients/a%22b%2Fc/fhir': { body: {} } });

    expect((await download('a"b/c')).headers.get('Content-Disposition')).toBe(
      'attachment; filename="healthpack-patient-abc.json"',
    );
  });
});
