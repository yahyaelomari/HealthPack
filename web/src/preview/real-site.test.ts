import { beforeEach, expect, it, vi } from 'vitest';
import { json, serve } from '../../test/server';

beforeEach(() => vi.resetModules());

const ask = async () => (await import('./real-site')).realSite();

it('finds the real system when it is on, and asks it only now and then', async () => {
  const site = await serve((_, response) => json(response, 200, { status: 'UP' }));
  vi.stubEnv('REAL_SITE_URL', `${site.url}/`);

  expect(await ask()).toBe(site.url);
  expect(await ask()).toBe(site.url);

  expect(site.received.map(({ url }) => url)).toEqual(['/health']);
  await site.close();
});

it('is off when nothing answers, or something else does', async () => {
  const broken = await serve((_, response) => json(response, 502, {}));
  vi.stubEnv('REAL_SITE_URL', broken.url);
  expect(await ask()).toBeNull();
  await broken.close();

  vi.resetModules();
  expect(await ask()).toBeNull();
});

it('asks nobody without an address', async () => {
  expect(await ask()).toBeNull();
});
