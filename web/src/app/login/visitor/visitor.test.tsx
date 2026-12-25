// @vitest-environment jsdom
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { CookieJar } from '../../../../test/cookies';
import { renderPage, screen, within } from '../../../../test/react';
import { readSession, type Session } from '@/lib/session';
import { realSite } from '@/preview/real-site';
import { type Settings, settings } from '@/lib/settings';
import Visitor from './page';

vi.mock('@/lib/settings', () => ({ settings: vi.fn() }));
vi.mock('@/lib/session', () => ({ readSession: vi.fn() }));
vi.mock('@/preview/real-site', () => ({ realSite: vi.fn() }));
const jar = vi.hoisted(() => ({ current: undefined as unknown }));
vi.mock('next/headers', () => ({ cookies: async () => jar.current }));
vi.mock('next/navigation', () => ({
  notFound: () => {
    throw new Error('not found');
  },
  redirect: (address: string) => {
    throw new Error(`to ${address}`);
  },
}));

const open = (demo: boolean, returnTo?: string) => {
  vi.mocked(settings).mockReturnValue({ demo, contact: { url: '', phones: [] as string[] } } as unknown as Settings);
  return Visitor({ params: Promise.resolve({}), searchParams: Promise.resolve({ returnTo }) });
};

/** Those who a visitor can be, and not the links at the top of the page. */
const logins = () => within(screen.getByRole('main')).getAllByRole('link').filter((link) => link.closest('li'));

describe('the start of a demo', () => {
  it('tells the logins and their password', async () => {
    await renderPage(open(true, '/results'));

    expect(screen.getByText('healthpack-demo')).toBeTruthy();
    const links = logins().map((link) => link.getAttribute('href'));
    expect(links).toEqual([
      '/login?as=dr.doe&returnTo=%2Fresults',
      '/login?as=pat.jones&returnTo=%2Fresults',
      '/login?as=sam.lee&returnTo=%2Fresults',
    ]);
  });

  it('never leads to another site', async () => {
    await renderPage(open(true, 'https://elsewhere.example/'));

    expect(logins()).toHaveLength(3);
    expect(logins().some((link) => link.getAttribute('href')?.includes('elsewhere'))).toBe(false);
  });

  it('does not exist at a clinic', async () => {
    await expect(open(false)).rejects.toThrow('not found');
  });
});

describe('the start of the preview', () => {
  const contact = { url: 'https://me.example/contact', phones: ['+1 555 0100', '+1 555 0101'] };
  const arrive = () => {
    vi.mocked(settings).mockReturnValue({ preview: true, contact } as Settings);
    return Visitor({ params: Promise.resolve({}), searchParams: Promise.resolve({}) });
  };

  beforeEach(() => {
    jar.current = new CookieJar();
    vi.mocked(readSession).mockResolvedValue(null);
    vi.mocked(realSite).mockResolvedValue(null);
  });

  it('leads to the real system when that is on, without a word', async () => {
    vi.mocked(realSite).mockResolvedValue('https://real.example');

    await expect(arrive()).rejects.toThrow('to https://real.example');
  });

  it('keeps whoever is inside already', async () => {
    vi.mocked(realSite).mockResolvedValue('https://real.example');
    vi.mocked(readSession).mockResolvedValue({ accessToken: 'preview:pat.jones' } as Session);

    await renderPage(arrive());

    expect(screen.getByRole('link', { name: /The administrator/ })).toBeTruthy();
  });

  it('says first that it is only a preview, and whom to ask for the real system', async () => {
    await renderPage(arrive());

    const dialog = screen.getByRole('dialog', { name: 'The real system is asleep' });
    expect(dialog.textContent).toContain('Would you like to try the real one? Write to me or call');
    expect(screen.getByRole('link', { name: 'Contact me' }).getAttribute('href')).toBe(contact.url);
    expect(screen.getByRole('link', { name: '+1 555 0100' }).getAttribute('href')).toBe('tel:+15550100');

    await userEvent.click(screen.getByRole('button', { name: 'I understand, open the preview' }));

    expect(screen.queryByRole('dialog')).toBeNull();
    expect(document.cookie).toContain('preview-understood=1');
    expect(screen.queryByText('healthpack-demo'), 'nobody needs a password').toBeNull();
  });

  it('offers the languages before anything has to be understood', async () => {
    await renderPage(arrive());

    const languages = within(screen.getByRole('dialog')).getByRole('form', { name: 'Language' });
    expect(within(languages).getAllByRole('button').map((button) => button.textContent)).toEqual([
      'العربية',
      'Français',
      'English',
    ]);
  });

  it('says it only once', async () => {
    const cookies = new CookieJar();
    cookies.set('preview-understood', '1', {});
    jar.current = cookies;

    await renderPage(arrive());

    expect(screen.queryByRole('dialog', { hidden: true })).toBeNull();
  });
});
