import { closeSync, openSync, readFileSync } from 'node:fs';
import { test as base, type Browser, expect, type Page } from '@playwright/test';

/** A user in Keycloak. scripts/e2e.sh makes them with Keycloak's own command line, as the clinic would. */
export interface Login {
  id: string;
  username: string;
  /** Only when it isn't the one that all people of this run have. */
  password?: string;
}

interface Logins {
  password: string;
  admins: Login[];
  pharmacist: Login;
  patients: Login[];
  practitioners: Login[];
}

const FOLDER = process.env['PEOPLE'] ?? '../.factory/e2e/people';
const logins = JSON.parse(readFileSync(`${FOLDER}/logins.json`, 'utf8')) as Logins;

export const { pharmacist } = logins;

/** Each worker has its own: Keycloak refuses two logins of one user at the same moment, as an attack. */
export function anAdministrator(): Login {
  const login = logins.admins[base.info().parallelIndex];
  if (!login) {
    throw new Error('There are more workers than administrators. scripts/e2e.sh decides how many there are');
  }
  return login;
}

/** A login that belongs to nobody yet. Two flows at the same time never get the same one: only one can make the file. */
export function freshLogin(kind: 'patients' | 'practitioners'): Login {
  const free = logins[kind].find(({ username }) => {
    try {
      closeSync(openSync(`${FOLDER}/${username}.taken`, 'wx'));
      return true;
    } catch {
      return false;
    }
  });
  if (!free) {
    throw new Error(`No login is left for ${kind}. scripts/e2e.sh decides how many there are`);
  }
  return free;
}

/** Everybody has a browser of their own: other cookies, other login. */
export type Enter = (login: Login) => Promise<Page>;

export const test = base.extend<{ enter: Enter }>({
  enter: async ({ browser }, use) => {
    const visitors: Visitor[] = [];
    await use(async (login) => {
      const visitor = await openBrowser(browser);
      visitors.push(visitor);
      await logIn(visitor.page, login);
      return visitor.page;
    });
    await Promise.all(visitors.map(({ page }) => page.context().close()));
    // React says so here when a page isn't what the server sent, and the visitor may not notice
    expect(
      visitors.flatMap(({ broken }) => broken),
      'errors in the browser',
    ).toEqual([]);
  },
});

interface Visitor {
  page: Page;
  broken: string[];
}

async function openBrowser(browser: Browser): Promise<Visitor> {
  const context = await browser.newContext();
  const page = await context.newPage();
  const broken: string[] = [];
  page.on('pageerror', ({ message }) => broken.push(message));
  return { page, broken };
}

async function logIn(page: Page, { username, password = logins.password }: Login): Promise<void> {
  // Not the start page: a demo shows its public logins there first
  await page.goto('/login');
  await page.getByLabel('Username or email').fill(username);
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Sign In' }).click();
  await expect(page.getByRole('button', { name: 'Log out' })).toBeVisible();
}

export { expect };
