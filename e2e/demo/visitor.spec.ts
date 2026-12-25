import { expect, type Login, test } from '../people';

/** What infra/production/demo.sh makes. Everybody may know these logins, so what matters is what nobody can do. */
const known = (username: string): Login => ({ id: username, username, password: 'healthpack-demo' });

test('8 The demo: each login has something to look at', async ({ enter }) => {
  const doctor = await enter(known('dr.doe'));
  const visits = doctor.getByRole('list', { name: 'Appointments' }).getByRole('listitem');
  await expect(visits.filter({ hasText: 'Amina Berrada' })).toContainText('Sore throat');

  const patient = await enter(known('pat.jones'));
  await expect(patient.getByText('Your next appointment')).toBeVisible();
  await expect(patient.getByRole('main')).toContainText('Dr. Jamie Doe');

  const counter = await enter(known('sam.lee'));
  await counter.getByLabel('Last name').fill('Jones');
  await counter.getByRole('button', { name: 'Search' }).click();
  await counter.getByRole('button', { name: /^Show the prescriptions of Pat Jones/ }).click();
  await expect(counter.getByRole('main')).toContainText('amlodipine 5 MG Oral Tablet');
});

test('8 The demo: a visitor who knows nothing finds a login', async ({ browser }) => {
  const page = await browser.newPage();
  await page.goto('/results');
  const password = await page.getByText('healthpack-demo', { exact: true }).innerText();
  await page.getByRole('link', { name: /pat\.jones/ }).click();

  await expect(page.getByLabel('Login or email address')).toHaveValue('pat.jones');
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Log in' }).click();

  await expect(page, 'the page that the visitor wanted').toHaveURL(/\/results$/);
  await expect(page.getByRole('note')).toContainText('This is a demo with invented people');
  await page.close();
});

test('8 The demo: whoever chose no language reads Arabic, on Keycloak’s page too', async ({ browser }) => {
  const context = await browser.newContext({ storageState: { cookies: [], origins: [] } });
  const page = await context.newPage();
  await page.goto('/');
  await expect(page.locator('html')).toHaveAttribute('dir', 'rtl');
  await page.getByRole('link', { name: /dr\.doe/ }).click();

  await expect(page.locator('html')).toHaveAttribute('lang', 'ar');
  await expect(page.locator('html')).toHaveAttribute('dir', 'rtl');
  await expect(page.getByLabel('اسم الدخول أو البريد الإلكتروني')).toHaveValue('dr.doe');
  await expect(page.getByText('healthpack-demo'), 'the password that everybody may know').toBeVisible();
  await page.getByLabel('كلمة المرور', { exact: true }).fill('healthpack-demo');
  await page.getByRole('button', { name: 'تسجيل الدخول' }).click();

  await expect(page).toHaveURL(/\/today$/);
  await expect(page.locator('html')).toHaveAttribute('dir', 'rtl');
  await context.close();
});

test('8 The demo: a visitor can’t lock out the others with wrong passwords', async ({ browser, enter }) => {
  const page = await browser.newPage();
  await page.goto('/login');
  // A clinic's server blocks the login after five
  for (let attempt = 1; attempt <= 6; attempt++) {
    await page.getByLabel('Login or email address').fill('sam.lee');
    await page.getByLabel('Password', { exact: true }).fill(`wrong-${attempt}`);
    const answer = page.waitForResponse((response) => response.request().method() === 'POST');
    await page.getByRole('button', { name: 'Log in' }).click();
    await answer;
    await expect(page.getByText('This login and this password don’t belong together.')).toBeVisible();
  }
  await page.close();

  await enter(known('sam.lee'));
});

test('8 The demo: a visitor can’t lock out the others with a new password', async ({ enter }) => {
  const page = await enter(known('pat.jones'));
  const realm = 'https://id.healthpack.test/realms/healthpack';
  // Keycloak offers this to everybody who is logged in, to whoever knows the address
  const change = new URLSearchParams({
    client_id: 'healthpack-web',
    response_type: 'code',
    scope: 'openid',
    redirect_uri: 'https://healthpack.test/login/callback',
    code_challenge_method: 'S256',
    code_challenge: 'invented-and-long-enough-to-be-taken-for-real',
    kc_action: 'UPDATE_PASSWORD',
  });
  await page.goto(`${realm}/protocol/openid-connect/auth?${change}`);
  await expect(page, 'Keycloak sends the visitor back').toHaveURL(/^https:\/\/healthpack\.test\//);
  await expect(page.getByLabel('New Password')).toHaveCount(0);

  const account = await page.goto(`${realm}/account/`);
  expect(account?.status(), 'the page of the account').toBe(404);

  await enter(known('pat.jones'));
});
