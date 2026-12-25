import { closeSync, openSync, readFileSync } from 'node:fs';
import { test as base, type Browser, expect, type Page } from '@playwright/test';
import { reading } from './language';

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

/** What somebody sees who logs in: Keycloak's page, and then the app. */
const WORDS = {
  en: { login: 'Login or email address', password: 'Password', logIn: 'Log in', logOut: 'Log out' },
  ar: { login: 'اسم الدخول أو البريد الإلكتروني', password: 'كلمة المرور', logIn: 'تسجيل الدخول', logOut: 'تسجيل الخروج' },
};
type Language = keyof typeof WORDS;

/** Everybody has a browser of their own: other cookies, other login. */
export type Enter = (login: Login, language?: Language) => Promise<Page>;

export const test = base.extend<{ enter: Enter }>({
  enter: async ({ browser }, use) => {
    const visitors: Visitor[] = [];
    await use(async (login, language = 'en') => {
      const visitor = await openBrowser(browser, language);
      visitors.push(visitor);
      await logIn(visitor.page, login, language);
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

async function openBrowser(browser: Browser, language: Language): Promise<Visitor> {
  const { baseURL = '' } = base.info().project.use;
  const context = await browser.newContext({ storageState: reading(language, baseURL) });
  const page = await context.newPage();
  const broken: string[] = [];
  page.on('pageerror', ({ message }) => broken.push(message));
  return { page, broken };
}

async function logIn(page: Page, { username, password = logins.password }: Login, language: Language): Promise<void> {
  const words = WORDS[language];
  // Not the start page: a demo shows its public logins there first
  await page.goto('/login');
  await page.getByLabel(words.login).fill(username);
  await page.getByLabel(words.password, { exact: true }).fill(password);
  await page.getByRole('button', { name: words.logIn }).click();
  await expect(page.getByRole('button', { name: words.logOut })).toBeVisible();
}

export { expect };
