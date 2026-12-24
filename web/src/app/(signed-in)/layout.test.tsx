// @vitest-environment jsdom
import { render, screen } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { me } from '@/lib/me';
import { type Settings, settings } from '@/lib/settings';
import SignedIn from './layout';

vi.mock('@/lib/me', () => ({ me: vi.fn() }));
vi.mock('@/lib/settings', () => ({ settings: vi.fn() }));
vi.mock('@/components/navigation', () => ({ Navigation: () => null }));
vi.mock('./lab-alerts', () => ({ LabAlerts: () => null }));

const page = async () => render(await SignedIn({ children: 'What the page shows' }));

describe('every page', () => {
  beforeEach(() => {
    vi.mocked(me).mockResolvedValue({
      ok: true,
      data: { subject: 's1', username: 'pat.jones', roles: ['PATIENT'], patientId: 'x1', practitionerId: null },
    });
  });

  it('says in a demo that others read along', async () => {
    vi.mocked(settings).mockReturnValue({ demo: true } as Settings);

    await page();

    expect(screen.getByRole('note').textContent).toContain('Others can read what you write here');
    expect(screen.getByText('What the page shows')).toBeTruthy();
  });

  it('says nothing about it at a clinic', async () => {
    vi.mocked(settings).mockReturnValue({ demo: false } as Settings);

    await page();

    expect(screen.queryByRole('note')).toBeNull();
    expect(screen.getByText('What the page shows')).toBeTruthy();
  });

  it('says in the preview that it is one, and leads out of it', async () => {
    const contact = { url: 'https://me.example/contact', phones: [] as string[] };
    vi.mocked(settings).mockReturnValue({ preview: true, contact } as unknown as Settings);

    await page();

    expect(screen.getByRole('complementary').textContent).toContain('Preview Simulated data, only in this browser.');
    expect(screen.getByRole('link', { name: 'Ask for the real system' }).getAttribute('href')).toBe(contact.url);
    expect(screen.getByRole('button', { name: 'Start over' })).toBeTruthy();
  });
});
