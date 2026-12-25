// @vitest-environment jsdom
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor } from '../../../../test/react';
import { forgetBrowser, pushKey, rememberBrowser, savePreferences } from './actions';
import { BrowserMessages } from './browser-messages';
import { PreferencesForm } from './preferences-form';

vi.mock('./actions', () => ({
  forgetBrowser: vi.fn(),
  pushKey: vi.fn(),
  rememberBrowser: vi.fn(),
  savePreferences: vi.fn(),
}));

const ADDRESS = { endpoint: 'https://push.example/1', keys: { p256dh: 'k', auth: 'a' } };

/** A browser that can show messages, with its own idea of whether it is subscribed. */
function browserThat({ allows = 'granted', subscribed = false }: { allows?: string; subscribed?: boolean }) {
  const subscription = {
    toJSON: () => ({ ...ADDRESS, expirationTime: null }),
    unsubscribe: vi.fn(async () => {
      current = null;
      return true;
    }),
  };
  let current = subscribed ? subscription : null;
  const pushManager = {
    getSubscription: async () => current,
    subscribe: vi.fn(async () => (current = subscription)),
  };
  const permission = { permission: subscribed ? 'granted' : 'default', requestPermission: vi.fn(async () => allows) };
  permission.requestPermission.mockImplementation(async () => (permission.permission = allows));
  vi.stubGlobal('Notification', permission);
  vi.stubGlobal('PushManager', class {});
  const worker = { pushManager };
  Object.defineProperty(navigator, 'serviceWorker', {
    configurable: true,
    value: { register: async () => worker, ready: Promise.resolve(worker) },
  });
  return { pushManager, subscription };
}

const button = (name: string) => screen.findByRole('button', { name });

beforeEach(() => {
  vi.unstubAllGlobals();
  Reflect.deleteProperty(navigator, 'serviceWorker');
  vi.mocked(pushKey).mockReset().mockResolvedValue({ ok: true, data: 'public-key' });
  vi.mocked(rememberBrowser).mockReset().mockResolvedValue({ ok: true, data: 's1' });
  vi.mocked(forgetBrowser).mockReset().mockResolvedValue(null);
});

describe('messages on this device', () => {
  it('are turned on with the clinic’s key, and then off again', async () => {
    const { pushManager, subscription } = browserThat({});
    render(<BrowserMessages />);

    await userEvent.click(await button('Show messages here'));

    await button('Stop messages here');
    expect(pushManager.subscribe).toHaveBeenCalledWith({ userVisibleOnly: true, applicationServerKey: 'public-key' });
    expect(rememberBrowser).toHaveBeenCalledWith(ADDRESS);

    await userEvent.click(await button('Stop messages here'));
    await button('Show messages here');
    expect(forgetBrowser).toHaveBeenCalledWith(ADDRESS);
    expect(subscription.unsubscribe).toHaveBeenCalledOnce();
  });

  it('stay off when the clinic could not note them', async () => {
    const { subscription } = browserThat({});
    const problem = { status: 503, detail: 'Please try again', correlationId: null };
    vi.mocked(rememberBrowser).mockResolvedValue({ ok: false, problem });
    render(<BrowserMessages />);

    await userEvent.click(await button('Show messages here'));

    expect(await screen.findByRole('alert')).toHaveTextContent('Please try again');
    expect(subscription.unsubscribe).toHaveBeenCalledOnce();
    await button('Show messages here');
  });

  it('are not asked for again once someone said no', async () => {
    const { pushManager } = browserThat({ allows: 'denied' });
    render(<BrowserMessages />);

    await userEvent.click(await button('Show messages here'));

    expect(await screen.findByText(/You have blocked messages/)).toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
    expect(pushManager.subscribe).not.toHaveBeenCalled();
  });

  it('say so when they are not set up here, and in a browser that cannot show them', async () => {
    browserThat({});
    const problem = { status: 404, detail: 'Messages in the browser are not set up here', correlationId: null };
    vi.mocked(pushKey).mockResolvedValue({ ok: false, problem });
    const { unmount } = render(<BrowserMessages />);
    await userEvent.click(await button('Show messages here'));
    expect(await screen.findByRole('alert')).toHaveTextContent('not set up here');
    unmount();

    vi.unstubAllGlobals();
    Reflect.deleteProperty(navigator, 'serviceWorker');
    render(<BrowserMessages />);
    expect(await screen.findByText(/add HealthPack to the home screen/)).toBeInTheDocument();
  });
});

it('say so when the browser itself refuses', async () => {
  const { pushManager } = browserThat({});
  pushManager.subscribe.mockRejectedValue(new Error('no'));
  render(<BrowserMessages />);

  await userEvent.click(await button('Show messages here'));

  expect(await screen.findByRole('alert')).toHaveTextContent('This browser did not agree to show messages');
});

describe('the preferences', () => {
  it('start as they are, and show the hours only when they matter', async () => {
    vi.mocked(savePreferences).mockResolvedValue({ saved: true });
    render(
      <PreferencesForm
        preferences={{
          emailEnabled: true,
          smsEnabled: false,
          quietStart: '21:30:00',
          quietEnd: '07:00:00',
          timeZone: 'Europe/Paris',
        }}
      />,
    );
    expect(screen.getByLabelText('By email')).toBeChecked();
    expect(screen.getByLabelText('By text message')).not.toBeChecked();
    expect(screen.getByLabelText('From')).toHaveValue('21:30');

    await userEvent.click(screen.getByLabelText('Keep messages back during quiet hours'));
    expect(screen.queryByLabelText('From')).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('Saved'));
    const form = vi.mocked(savePreferences).mock.calls[0]?.[1];
    expect([form?.get('email'), form?.get('sms'), form?.get('quiet'), form?.get('timeZone')]).toEqual([
      'on',
      null,
      null,
      'Europe/Paris',
    ]);
  });

  it('stay as they were chosen, saved or refused', async () => {
    const problem = { status: 503, detail: 'Please try again', correlationId: null };
    vi.mocked(savePreferences).mockResolvedValueOnce({ saved: false, problem }).mockResolvedValueOnce({ saved: true });
    render(
      <PreferencesForm
        preferences={{ emailEnabled: true, smsEnabled: false, quietStart: null, quietEnd: null, timeZone: 'Europe/Paris' }}
      />,
    );
    await userEvent.click(screen.getByLabelText('By text message'));
    await userEvent.click(screen.getByLabelText('Keep messages back during quiet hours'));

    await userEvent.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Please try again');
    expect(screen.getByLabelText('By text message')).toBeChecked();
    expect(screen.getByLabelText('Keep messages back during quiet hours')).toBeChecked();

    await userEvent.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('Saved'));
    expect(screen.getByLabelText('Keep messages back during quiet hours')).toBeChecked();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });
});
