// @vitest-environment jsdom
import userEvent from '@testing-library/user-event';
import { revalidatePath } from 'next/cache';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { gatewayWith } from '../../../test/gateway';
import { renderPage, screen } from '../../../test/react';
import { linkLogin, takeLoginAway } from './link-login-action';
import { LoginCard } from './login-card';

let gateway: Awaited<ReturnType<typeof gatewayWith>>;
vi.mock('next/headers', () => ({ cookies: async () => gateway.cookies }));
vi.mock('next/cache', () => ({ revalidatePath: vi.fn() }));
beforeEach(() => {
  vi.mocked(revalidatePath).mockReset();
});
afterEach(() => gateway.server.close());

const LINK = { id: 'l1', subject: 'user-1', type: 'PATIENT', targetId: 'x1', createdAt: '2026-03-02T10:00:00Z' };
const press = (name: string) => userEvent.click(screen.getByRole('button', { name }));

describe('the login of a record', () => {
  it('is named with the day it was connected, and only taken away in a second step', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/identity/links': { body: [LINK] },
      'DELETE /api/v1/identity/links/l1': { status: 204 },
    });
    await renderPage(<LoginCard type="PATIENT" targetId="x1" />);

    expect(gateway.asked()).toEqual(['GET /api/v1/identity/links?type=PATIENT&targetId=x1']);
    expect(screen.getByText(/connected since Monday,? 2 March/)).toBeInTheDocument();
    expect(screen.getByText('user-1')).toBeInTheDocument();
    expect(screen.queryByLabelText('ID of the user')).not.toBeInTheDocument();
    expect(screen.getByRole('group')).not.toHaveAttribute('open');

    await userEvent.click(screen.getByText('Take the login away'));
    expect(screen.getByText(/can’t open their record any more, from that moment on/)).toBeInTheDocument();
    await press('Yes, take it away');

    await vi.waitFor(() => expect(revalidatePath).toHaveBeenCalledWith('/patients/x1'));
    expect(gateway.asked()).toContain('DELETE /api/v1/identity/links/l1');
  });

  it('says what a practitioner can still do, whose role is in Keycloak', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/identity/links': { body: [{ ...LINK, type: 'PRACTITIONER', targetId: 'p1' }] },
    });
    await renderPage(<LoginCard type="PRACTITIONER" targetId="p1" />);

    expect(screen.getByText(/can still read records, so switch that role off in Keycloak too/)).toBeInTheDocument();
  });

  it('can be given when there is none', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/identity/links': { body: [] },
      'POST /api/v1/identity/links': { status: 201, body: LINK },
    });
    await renderPage(<LoginCard type="PATIENT" targetId="x1" />);
    expect(screen.queryByText('Take the login away')).not.toBeInTheDocument();

    await userEvent.type(screen.getByLabelText('ID of the user'), 'user-1');
    await press('Connect this login');

    await vi.waitFor(() => expect(revalidatePath).toHaveBeenCalledWith('/patients/x1'));
    expect(JSON.parse(gateway.server.received.at(-1)?.body ?? '')).toEqual({
      subject: 'user-1',
      type: 'PATIENT',
      targetId: 'x1',
    });
  });

  it('is neither offered nor taken away while nobody knows whether there is one', async () => {
    gateway = await gatewayWith({ 'GET /api/v1/identity/links': { status: 503 } });
    await renderPage(<LoginCard type="PATIENT" targetId="x1" />);

    expect(screen.getByRole('alert')).toHaveTextContent('does not answer right now');
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('stays, with the reason, when it could not be taken away', async () => {
    gateway = await gatewayWith({
      'GET /api/v1/identity/links': { body: [LINK] },
      'DELETE /api/v1/identity/links/l1': { status: 503 },
    });
    await renderPage(<LoginCard type="PATIENT" targetId="x1" />);

    await userEvent.click(screen.getByText('Take the login away'));
    await press('Yes, take it away');

    expect(await screen.findByRole('alert')).toHaveTextContent('does not answer right now');
    expect(revalidatePath).not.toHaveBeenCalled();
  });
});

describe('taking a login away', () => {
  it('is done as well when a colleague was faster', async () => {
    gateway = await gatewayWith({ 'DELETE /api/v1/identity/links/l1': { status: 404 } });

    expect(await takeLoginAway('l1', 'PRACTITIONER', 'p1')).toBeNull();
    expect(revalidatePath).toHaveBeenCalledWith('/practitioners/p1');
  });
});

it('a login that is refused changes nothing on the page', async () => {
  gateway = await gatewayWith({ 'POST /api/v1/identity/links': { status: 409, body: { detail: 'linked already' } } });
  const form = new FormData();
  form.set('subject', 'user-1');

  expect(await linkLogin('PATIENT', 'x1', null, form)).toMatchObject({ linked: false });
  expect(revalidatePath).not.toHaveBeenCalled();
});
