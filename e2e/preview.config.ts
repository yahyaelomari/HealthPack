import { randomBytes } from 'node:crypto';
import { defineConfig } from '@playwright/test';
import { reading } from './language';

const SITE = 'http://localhost:3030';

/** scripts/preview-test.sh starts this in a container that holds the built web app and nothing else of HealthPack. */
export default defineConfig({
  testDir: 'preview',
  outputDir: process.env['RESULTS'] ?? '../.factory/e2e/preview',
  reporter: './reporter.ts',
  workers: 3,
  fullyParallel: true,
  retries: 0,
  timeout: 90_000,
  expect: { timeout: 15_000 },
  use: {
    baseURL: SITE,
    storageState: reading('en', SITE),
    locale: 'en-GB',
    timezoneId: 'Europe/Paris',
    actionTimeout: 15_000,
    navigationTimeout: 15_000,
    screenshot: 'only-on-failure',
    trace: 'retain-on-failure',
  },
  webServer: {
    command: 'node /web/server.js',
    url: `${SITE}/health`,
    timeout: 20_000,
    env: {
      // Or it only listens on the name that Docker gave the container
      HOSTNAME: '0.0.0.0',
      PORT: '3030',
      PREVIEW: 'true',
      APP_URL: SITE,
      SESSION_SECRET: randomBytes(32).toString('hex'),
      CLINIC_TIME_ZONE: 'Europe/Paris',
      CONTACT_URL: 'https://contact.example/',
      CONTACT_PHONES: '+1 555 0100',
    },
  },
});
