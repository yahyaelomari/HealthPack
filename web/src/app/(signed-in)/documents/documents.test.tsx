// @vitest-environment jsdom
import { afterEach, expect, it, vi } from 'vitest';
import { gatewayWith, me, pageOf } from '../../../../test/gateway';
import { renderPage, screen } from '../../../../test/react';
import Documents from './page';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));

const paper = (id: string, type: string, signed: boolean) => ({
  id,
  patientId: 'x1',
  type,
  signed,
  createdAt: '2026-12-01T09:00:00Z',
});

async function show(papers: object[], query: Record<string, string> = {}) {
  gateway = await gatewayWith({ 'GET /api/v1/identity/me': me(), 'GET /api/v1/documents': pageOf(papers) });
  await renderPage(Documents({ params: Promise.resolve({}), searchParams: Promise.resolve(query) }));
}
afterEach(() => gateway.server.close());

it('says that the documents are signed, and which one isn’t', async () => {
  await show([paper('d1', 'LAB_REPORT', true), paper('d2', 'INVOICE', false)]);

  expect(screen.getByText(/^Signed by the clinic/)).toBeInTheDocument();
  const [report, invoice] = screen.getAllByRole('listitem');
  expect(report).not.toHaveTextContent('not signed');
  expect(invoice).toHaveTextContent('not signed');
  expect(screen.getByRole('link', { name: /^Download the PDF: Lab report/ })).toHaveAttribute('href', '/documents/d1/file');
});

it('doesn’t claim a signature that none of them has', async () => {
  await show([paper('d2', 'INVOICE', false)]);

  expect(screen.queryByText(/signed/i)).not.toBeInTheDocument();
});

it('says so when a file could not be opened', async () => {
  await show([paper('d1', 'LAB_REPORT', true)], { problem: '' });

  expect(screen.getByRole('alert')).toBeInTheDocument();
  expect(screen.getAllByRole('listitem')).toHaveLength(1);
});
