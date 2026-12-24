// @vitest-environment jsdom
import { render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { type Settings, settings } from '@/lib/settings';
import Visitor from './page';

vi.mock('@/lib/settings', () => ({ settings: vi.fn() }));
vi.mock('next/navigation', () => ({
  notFound: () => {
    throw new Error('not found');
  },
}));

const open = (demo: boolean, returnTo?: string) => {
  vi.mocked(settings).mockReturnValue({ demo } as Settings);
  return Visitor({ params: Promise.resolve({}), searchParams: Promise.resolve({ returnTo }) });
};

describe('the start of a demo', () => {
  it('tells the logins and their password', async () => {
    render(await open(true, '/results'));

    expect(screen.getByText('healthpack-demo')).toBeTruthy();
    const links = screen.getAllByRole('link').map((link) => link.getAttribute('href'));
    expect(links).toEqual([
      '/login?as=dr.doe&returnTo=%2Fresults',
      '/login?as=pat.jones&returnTo=%2Fresults',
      '/login?as=sam.lee&returnTo=%2Fresults',
    ]);
  });

  it('never leads to another site', async () => {
    render(await open(true, 'https://elsewhere.example/'));

    expect(screen.getAllByRole('link')[0]?.getAttribute('href')).not.toContain('elsewhere');
  });

  it('does not exist at a clinic', async () => {
    await expect(open(false)).rejects.toThrow('not found');
  });
});
