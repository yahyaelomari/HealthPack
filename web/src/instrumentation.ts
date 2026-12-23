import { settings } from '@/lib/settings';

/**
 * Next.js runs this once, when the server starts. If a setting is missing, its name is in the log and every request
 * fails, the health check included, so no traffic is sent here. Without this, the app would report itself healthy
 * and then fail on every page.
 */
export function register(): void {
  if (process.env.NEXT_RUNTIME === 'nodejs') settings();
}
