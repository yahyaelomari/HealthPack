import { defineConfig } from '@playwright/test';
import { reading } from './language';

const SITE = 'https://healthpack.test';

/**
 * scripts/e2e.sh starts this in a container next to the setup, and gives it the certificate that the setup made up for
 * itself. Only a browser that was told about it opens the pages.
 */
export default defineConfig({
  testDir: process.env['FLOWS'] ?? 'flows',
  outputDir: process.env['RESULTS'] ?? '../.factory/e2e/failed',
  reporter: './reporter.ts',
  // Each flow has people of its own, so they don't meet
  workers: 3,
  fullyParallel: true,
  // A flow that only works the second time is a finding, not a success
  retries: 0,
  timeout: 4 * 60_000,
  // Long enough for a service that does something for the first time, and for what travels through Kafka
  expect: { timeout: 30_000 },
  use: {
    baseURL: SITE,
    storageState: reading('en', SITE),
    locale: 'en-GB',
    timezoneId: 'Europe/Paris',
    actionTimeout: 30_000,
    navigationTimeout: 30_000,
    screenshot: 'only-on-failure',
    trace: 'retain-on-failure',
    launchOptions: {
      args: [
        `--ignore-certificate-errors-spki-list=${process.env['CERTIFICATE'] ?? ''}`,
        // Only what a visitor can reach. The storage of the documents has a public address on a real server too
        '--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE healthpack.test, EXCLUDE id.healthpack.test, EXCLUDE storage',
      ],
    },
  },
});
