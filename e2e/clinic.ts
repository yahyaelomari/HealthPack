import type { Locator, Page } from '@playwright/test';
import { anAdministrator, type Enter, expect, freshLogin, type Login } from './people';

/** What people do in the web app, a click at a time. Everything is found as they find it: by its role, label or text. */

export interface Patient {
  id: string;
  firstName: string;
  lastName: string;
  name: string;
  email: string;
  login: Login;
}

export interface Practitioner {
  id: string;
  name: string;
  email: string;
  login: Login;
}

export interface Hours {
  day: string;
  from: string;
  until: string;
  minutes: number;
}

/** Letters that nobody else has, so that a search finds one person, however often the flows run. */
const letters = () =>
  Array.from({ length: 7 }, () => String.fromCharCode(97 + Math.floor(Math.random() * 26))).join('');

export async function goTo(page: Page, entry: string): Promise<void> {
  await follow(page, page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: entry, exact: true }));
}

/** Clicks a link and waits until its page is there. Whoever reloads sooner stays on the page before it. */
async function follow(page: Page, link: Locator): Promise<void> {
  const address = await link.getAttribute('href');
  await link.click();
  await page.waitForURL(({ pathname }) => pathname === address);
}

export const part = (page: Page, title: string): Locator => page.getByRole('region', { name: title, exact: true });

/** The administrator registers somebody and says which login is theirs. */
export async function newPatient(enter: Enter, firstName: string): Promise<Patient> {
  const login = freshLogin('patients');
  const lastName = `Test${letters()}`;
  const email = `${login.username}@patients.example`;
  const page = await enter(anAdministrator());
  await page.getByRole('link', { name: 'Register a new patient' }).click();
  await page.getByLabel('First name').fill(firstName);
  await page.getByLabel('Last name').fill(lastName);
  await page.getByLabel('Birth date').fill('1984-05-17');
  await page.getByLabel('Email').fill(email);
  await page.getByRole('button', { name: 'Register' }).click();
  const name = `${firstName} ${lastName}`;
  await expect(page.getByRole('heading', { name, level: 1 })).toBeVisible();
  const id = lastOf(page);
  await link(page, login);
  await page.context().close();
  return { id, firstName, lastName, name, email, login };
}

export async function newPractitioner(enter: Enter, hours?: Hours): Promise<Practitioner> {
  const login = freshLogin('practitioners');
  const name = `Dr Test ${letters()}`;
  const email = `${login.username}@clinic.example`;
  const page = await enter(anAdministrator());
  await goTo(page, 'Practitioners');
  await page.getByRole('link', { name: 'Register a practitioner' }).click();
  await page.getByRole('textbox', { name: 'Name' }).fill(name);
  await page.getByRole('combobox', { name: 'Specialty' }).selectOption('Cardiology');
  await page.getByRole('textbox', { name: 'Registration number' }).fill(letters());
  await page.getByRole('button', { name: 'Register' }).click();
  await expect(page.getByRole('heading', { name, level: 1 })).toBeVisible();
  const id = lastOf(page);

  const saved = page.getByRole('status').getByText('Saved', { exact: true });
  await page.getByLabel('Email').fill(email);
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(saved).toHaveCount(1);
  if (hours) {
    await page.getByRole('button', { name: 'Add hours' }).click();
    await page.getByRole('combobox', { name: 'Day' }).selectOption(hours.day);
    await page.getByLabel('From', { exact: true }).fill(hours.from);
    await page.getByLabel('Until', { exact: true }).fill(hours.until);
    await page.getByLabel('Minutes each', { exact: true }).fill(String(hours.minutes));
    await page.getByRole('button', { name: 'Save the week' }).click();
    await expect(saved).toHaveCount(2);
  }
  await link(page, login);
  await page.context().close();
  return { id, name, email, login };
}

async function link(page: Page, { id }: Login): Promise<void> {
  await page.getByLabel('ID of the user').fill(id);
  await page.getByRole('button', { name: 'Connect this login' }).click();
  await expect(page.getByText(/^A login is connected since /)).toBeVisible();
}

/** The ID at the end of the address. */
const lastOf = (page: Page) => new URL(page.url()).pathname.split('/').at(-1) ?? '';

/** The free times that the patient sees, such as "Fri 25 Dec at 9:00". */
export const freeTimes = (page: Page): Locator => page.getByRole('button', { name: /^\w+ \d+ \w+ at \d+:\d\d$/ });

export async function openWeekOf(page: Page, practitioner: Practitioner): Promise<void> {
  await goTo(page, 'Home');
  await page.getByRole('navigation', { name: 'Everything' }).getByRole('link', { name: /^Book/ }).click();
  await page.getByRole('link', { name: `See the free times of ${practitioner.name}` }).click();
  await expect(freeTimes(page).first()).toBeVisible();
}

/** Books the first free time and says which one that was. */
export async function book(page: Page, practitioner: Practitioner, about: string): Promise<string> {
  await openWeekOf(page, practitioner);
  const first = freeTimes(page).first();
  const time = (await first.getAttribute('aria-label')) ?? '';
  await first.click();
  const dialog = page.getByRole('dialog', { name: time });
  await dialog.getByLabel('What is it about?').fill(about);
  await dialog.getByRole('button', { name: 'Book this time' }).click();
  await expect(page.getByRole('heading', { name: 'Your appointment is booked' })).toBeVisible();
  return time;
}

/** At night a message waits until the morning. The flows have to work at any hour. */
export async function wantMessagesAtNight(page: Page): Promise<void> {
  await goTo(page, 'Settings');
  await page.getByLabel('Keep messages back during quiet hours').uncheck();
  await page.getByRole('button', { name: 'Save' }).click();
  await expect(page.getByRole('status').getByText('Saved', { exact: true })).toBeVisible();
}

export async function findPatient(page: Page, { lastName }: Patient): Promise<void> {
  await page.getByLabel('Last name').fill(lastName);
  await page.getByRole('button', { name: 'Search' }).click();
}

export async function openRecord(page: Page, patient: Patient): Promise<void> {
  await goTo(page, 'Patients');
  await findPatient(page, patient);
  await page.getByRole('link', { name: `Open the record of ${patient.name}` }).click();
  await expect(page.getByRole('heading', { name: patient.name, level: 1 })).toBeVisible();
}

/** For somebody who just came, without an appointment. */
export async function startVisit(page: Page, patient: Patient, why: string): Promise<void> {
  await openRecord(page, patient);
  await page.getByRole('link', { name: 'Start a visit' }).click();
  await page.getByLabel('Why', { exact: true }).fill(why);
  await page.getByRole('button', { name: 'Start the visit' }).click();
  await expect(page.getByText('Going on now')).toBeVisible();
}

/** Types a part of a name and takes the entry of the official list. */
async function choose(where: Locator, field: string, typed: string, entry: string): Promise<void> {
  await where.getByRole('combobox', { name: field, exact: true }).fill(typed);
  await where.getByRole('option', { name: entry, exact: true }).click();
}

export async function measure(page: Page, what: string, value: string): Promise<void> {
  const measurements = part(page, 'Measurements');
  await choose(measurements, 'What', what, what);
  await measurements.getByLabel('Value').fill(value);
  await measurements.getByRole('button', { name: 'Record it' }).click();
  await expect(measurements.getByRole('listitem').filter({ hasText: what })).toContainText(value);
}

export async function diagnose(page: Page, diagnosis: string): Promise<void> {
  const diagnoses = part(page, 'Diagnoses');
  await choose(diagnoses, 'Diagnosis', diagnosis, diagnosis);
  await diagnoses.getByRole('button', { name: 'Add it' }).click();
  await expect(diagnoses.getByRole('listitem').filter({ hasText: diagnosis })).toContainText('Active');
}

/** The common blood test: what the official list of tests calls it, and what people read everywhere else. */
export const PANEL = { official: 'Basic metabolic 2000 panel - Serum or Plasma', name: 'Basic metabolic panel' };

export async function orderPanelAtOnce(page: Page): Promise<void> {
  const tests = part(page, 'Lab tests');
  await choose(tests, 'Test', PANEL.official, PANEL.official);
  await tests.getByLabel('How urgent').selectOption('At once');
  await tests.getByRole('button', { name: 'Order the test' }).click();
  await expect(tests.getByRole('listitem').filter({ hasText: PANEL.name })).toContainText('Waiting for the laboratory');
}

/** One appointment of a practitioner's day. */
export const inTheDay = (page: Page, { name }: Patient): Locator =>
  page.getByRole('list', { name: 'Appointments' }).getByRole('listitem').filter({ hasText: name });

/** Fills in a prescription and sends it. What comes of it is for the flow to say. */
export async function prescribe(page: Page, drug: string, refills = 0): Promise<void> {
  const prescriptions = part(page, 'Prescriptions');
  await choose(prescriptions, 'Drug', drug, drug);
  await prescriptions.getByLabel('How to take it').fill('1 tablet when needed');
  await prescriptions.getByLabel('Refills').fill(String(refills));
  await prescriptions.getByRole('button', { name: 'Prescribe', exact: true }).click();
}

export async function finishVisit(page: Page): Promise<void> {
  await page.getByRole('button', { name: 'Finish the visit' }).click();
  await page.waitForURL(({ pathname }) => pathname === '/today');
}

/** Loads a page again until it shows something that is made in the background. */
export async function reloadUntil(page: Page, seen: Locator, patience = 60_000): Promise<void> {
  await expect(async () => {
    await page.reload();
    await expect(seen).toBeVisible({ timeout: 2_000 });
  }).toPass({ timeout: patience, intervals: [1_000, 2_000, 5_000] });
}

/** One of the pages of a patient's record. */
export async function openTab(page: Page, tab: string): Promise<void> {
  await goTo(page, 'My record');
  await follow(page, page.getByRole('navigation', { name: 'My record' }).getByRole('link', { name: tab, exact: true }));
}

/** The patient opens one of their documents. It has to be a whole PDF with a signature in it. */
export async function expectPdf(page: Page, name: string): Promise<void> {
  await openTab(page, 'Documents');
  const document = page.getByRole('listitem').filter({ has: page.getByRole('heading', { name, exact: true }) });
  await reloadUntil(page, document);
  await expect(page.getByText('Signed by the clinic, so nobody can change them unseen.')).toBeVisible();
  await expect(document).not.toContainText('not signed');
  const arriving = page.waitForEvent('download');
  await document.getByRole('link', { name: `Download the PDF: ${name}` }).click();
  const chunks: Buffer[] = [];
  for await (const chunk of await (await arriving).createReadStream()) {
    chunks.push(chunk as Buffer);
  }
  const file = Buffer.concat(chunks).toString('latin1');
  expect(file.slice(0, 5)).toBe('%PDF-');
  expect(file.trimEnd().slice(-5)).toBe('%%EOF');
  expect(file).toContain('/ByteRange');
}
