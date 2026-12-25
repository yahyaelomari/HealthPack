import { type BrowserContext, expect, type Page, test } from '@playwright/test';

/** What the official list of tests calls it, and what people read everywhere else. */
const PANEL = { official: 'Basic metabolic 2000 panel - Serum or Plasma', name: 'Basic metabolic panel' };

/** Comes in like a visitor: reads what this is, and chooses who to be. */
async function arrive(context: BrowserContext, who: string): Promise<Page> {
  const page = await context.newPage();
  await page.goto('/');
  await page.getByRole('button', { name: 'I understand, open the preview' }).click();
  await page.getByRole('link', { name: new RegExp(`^${who}`) }).click();
  await expect(page.getByRole('complementary', { name: 'About this preview' })).toContainText('Simulated data');
  return page;
}

/** Changes who the visitor is. What was done stays. */
async function become(page: Page, who: string): Promise<void> {
  await page.getByRole('link', { name: 'Be somebody else' }).click();
  await page.getByRole('link', { name: new RegExp(`^${who}`) }).click();
  await expect(page.getByRole('button', { name: 'Log out' })).toBeVisible();
}

test('9 The preview: says what it is, and whom to ask for the real system', async ({ page }) => {
  await page.goto('/');
  const dialog = page.getByRole('dialog');
  await expect(dialog).toContainText('only the front end, with simulated data');
  await expect(dialog.getByRole('link', { name: 'Contact me' })).toHaveAttribute('href', 'https://contact.example/');
  await page.keyboard.press('Escape');
  await expect(dialog, 'only the button closes it').toBeVisible();
});

test('9 The preview: whoever doesn’t read Arabic finds their language before anything else', async ({ browser }) => {
  const context = await browser.newContext({ storageState: { cookies: [], origins: [] } });
  const page = await context.newPage();
  await page.goto('/');
  const dialog = page.getByRole('dialog');
  await expect(dialog).toContainText('النظام الحقيقي في وضع السكون');
  await expect(dialog, 'no language looks chosen by its ring').toBeFocused();
  await page.keyboard.press('Tab');
  await expect(dialog.getByRole('button', { name: 'العربية' })).toBeFocused();
  await dialog.getByRole('button', { name: 'Français' }).click();

  await expect(dialog.getByRole('heading')).toHaveText('Le vrai système est en veille');
  await expect(page.locator('html')).toHaveAttribute('dir', 'ltr');
  await context.close();
});

test('9 The preview: an invoice is paid without a card, and its receipt is a PDF', async ({ context }) => {
  const page = await arrive(context, 'The patient');
  await page.goto('/invoices');
  await page.getByRole('link', { name: /^Look at invoice/ }).first().click();
  await page.getByRole('button', { name: /^Pay / }).click();
  await page.getByRole('button', { name: /^Pretend to pay / }).click();
  await expect(page).toHaveURL(/\?paid$/);

  await page.goto('/documents');
  const receipt = page.getByRole('listitem').filter({ hasText: 'Receipt' });
  const link = receipt.getByRole('link', { name: /Download/ });
  const file = await page.request.get((await link.getAttribute('href')) ?? '');
  expect(file.headers()['content-type']).toBe('application/pdf');
  expect((await file.body()).toString('latin1')).toContain('PREVIEW - invented people');
});

test('9 The preview: a dangerous lab value reaches the doctor by itself', async ({ context }) => {
  const page = await arrive(context, 'The doctor');
  await page.goto('/visits/new?patient=bbbbbbbb-0000-4000-8000-000000000010');
  await page.getByLabel('Why', { exact: true }).fill('Weak and dizzy');
  await page.getByRole('button', { name: 'Start the visit' }).click();
  await expect(page.getByText('Going on now')).toBeVisible();

  const tests = page.getByRole('region', { name: 'Lab tests', exact: true });
  await tests.getByRole('combobox', { name: 'Test', exact: true }).fill(PANEL.official);
  await tests.getByRole('option', { name: PANEL.official, exact: true }).click();
  await tests.getByRole('button', { name: 'Order the test' }).click();
  await expect(tests.getByRole('listitem').filter({ hasText: PANEL.name })).toContainText('Waiting for the laboratory');
  // The laboratory of the preview needs half a minute
  const alert = page.getByRole('alert').filter({ hasText: 'Dangerous lab result: Elena Petrova' });
  await expect(alert).toContainText('Potassium', { timeout: 50_000 });

  await become(page, 'The administrator');
  await page.goto('/audit');
  const entries = page.getByRole('list', { name: 'Entries, newest first' }).getByRole('listitem');
  await expect(entries.filter({ hasText: 'Dangerous lab value reported' }).first()).toContainText('Elena Petrova');
  await page.getByRole('button', { name: /^Check (now|again)$/ }).click();
  await expect(page.getByText('The chain is whole')).toBeVisible();
});

test('9 The preview: somebody answers in the chat, on the open page', async ({ context }) => {
  const page = await arrive(context, 'The patient');
  await page.goto('/chat');
  await page.getByRole('link', { name: /Dr\. Jamie Doe/ }).click();
  await page.getByRole('textbox').fill('Is my next appointment still on?');
  await page.getByRole('button', { name: 'Send' }).click();
  await expect(page.getByText('A prepared answer: nobody is behind this preview').last()).toBeVisible();
});
