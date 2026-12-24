import { afterEach, describe, expect, it, vi } from 'vitest';

import { register } from '../instrumentation';
import { settings } from './settings';

afterEach(() => vi.unstubAllEnvs());

describe('the settings', () => {
  it('come from the environment, without a slash at the end of an address', () => {
    vi.stubEnv('SESSION_SECRET', 'a'.repeat(32));
    vi.stubEnv('APP_URL', 'https://care.example.com/');

    expect(settings()).toMatchObject({ appUrl: 'https://care.example.com', clientId: 'healthpack-web' });
  });

  it('make it a demo only when they say exactly that', () => {
    vi.stubEnv('SESSION_SECRET', 'a'.repeat(32));
    expect(settings().demo).toBe(false);
    vi.stubEnv('DEMO', 'false');
    expect(settings().demo).toBe(false);
    vi.stubEnv('DEMO', 'true');
    expect(settings().demo).toBe(true);
  });

  it('refuse a short session secret', () => {
    vi.stubEnv('SESSION_SECRET', 'a'.repeat(31));

    expect(() => settings()).toThrow('SESSION_SECRET must be set');
  });

  it('are checked when the server starts, so a wrong one never looks healthy', () => {
    vi.stubEnv('NEXT_RUNTIME', 'nodejs');
    vi.stubEnv('SESSION_SECRET', '');

    expect(() => register()).toThrow('SESSION_SECRET must be set');
  });

  it('have a known session secret in development only', () => {
    vi.stubEnv('SESSION_SECRET', undefined);
    vi.stubEnv('NODE_ENV', 'development');
    expect(settings().sessionSecret).not.toBe('');

    vi.stubEnv('NODE_ENV', 'production');
    expect(() => settings()).toThrow('SESSION_SECRET must be set');
  });
});
