import { book, findPatient, goTo, newPatient, newPractitioner } from '../clinic';
import { expect, test } from '../people';
import { tomorrow } from '../times';

test('6 Chat: a patient and a practitioner write to each other live', async ({ enter }) => {
  const practitioner = await newPractitioner(enter, tomorrow());
  const patient = await newPatient(enter, 'Hanna');
  const patientsPage = await enter(patient.login);
  const page = await enter(practitioner.login);
  await book(patientsPage, practitioner, 'A question first');

  await test.step('both open the conversation', async () => {
    await goTo(patientsPage, 'Chat');
    await patientsPage.getByRole('link', { name: 'Write to someone' }).click();
    await patientsPage.getByRole('button', { name: `Write to ${practitioner.name}` }).click();
    await expect(patientsPage.getByRole('heading', { name: practitioner.name })).toBeVisible();

    await goTo(page, 'Chat');
    await page.getByRole('link', { name: 'Write to a patient' }).click();
    await findPatient(page, patient);
    await page.getByRole('button', { name: `Write to ${patient.name}` }).click();
    await expect(page.getByRole('heading', { name: patient.name })).toBeVisible();
    // Each one sees that the other one came
    await expect(page.getByRole('status').getByText('Is here', { exact: true })).toBeVisible();
    await expect(patientsPage.getByRole('status').getByText('Is here', { exact: true })).toBeVisible();
  });

  await test.step('what one writes, the other one reads at once', async () => {
    await patientsPage.getByLabel('Your message').pressSequentially('Should I come without breakfast?');
    await expect(page.getByText(`${patient.name} is typing…`)).toBeVisible();
    await patientsPage.getByRole('button', { name: 'Send' }).click();
    await expect(page.getByRole('log').getByText('Should I come without breakfast?')).toBeVisible();

    await page.getByLabel('Your message').fill('Yes, and drink some water.');
    await page.getByLabel('Your message').press('Enter');
    await expect(patientsPage.getByRole('log').getByText('Yes, and drink some water.')).toBeVisible();
    const own = page.getByRole('log').getByRole('listitem').filter({ hasText: 'Yes, and drink some water.' });
    await expect(own).toContainText('read');
  });
});

test('6 The assistant: only while the patient allows it, and honest when it isn’t there', async ({ enter }) => {
  const practitioner = await newPractitioner(enter);
  const patient = await newPatient(enter, 'Ivo');
  const page = await enter(patient.login);

  await test.step('without a yes it doesn’t answer', async () => {
    await goTo(page, 'Chat');
    await page.getByRole('button', { name: 'Ask the AI assistant' }).click();
    await expect(page.getByRole('heading', { name: 'AI assistant' })).toBeVisible();
    await ask('What does my last lab report say?');
    await expect(page.getByRole('alert').filter({ hasText: 'may not read your documents' })).toBeVisible();
  });

  await test.step('with a yes it says that it isn’t available, because this setup has no keys for it', async () => {
    await page.getByRole('link', { name: 'Open Privacy' }).click();
    await page.getByRole('button', { name: 'Allow the assistant' }).click();
    await expect(page.getByRole('status').filter({ hasText: 'Allowed since' })).toBeVisible();
    await openAssistant();
    await ask('And what was my potassium?');
    await expect(page.getByRole('alert').filter({ hasText: 'The assistant can’t answer right now.' })).toBeVisible();
  });

  await test.step('the patient takes it back', async () => {
    await goTo(page, 'Settings');
    await page.getByRole('link', { name: 'Privacy', exact: true }).click();
    await page.getByRole('button', { name: 'Stop allowing it' }).click();
    await expect(page.getByRole('status').filter({ hasText: 'Not allowed since' })).toBeVisible();
    await expect(page.getByRole('listitem').filter({ hasText: 'Allowed on' })).toContainText('and stopped on');
    await openAssistant();
    await ask('Are you still there?');
    await expect(page.getByRole('alert').filter({ hasText: 'may not read your documents' })).toBeVisible();
  });

  await test.step('a practitioner can’t decide that, and has no assistant', async () => {
    const other = await enter(practitioner.login);
    await goTo(other, 'Chat');
    await expect(other.getByRole('link', { name: 'Write to a patient' })).toBeVisible();
    await expect(other.getByRole('button', { name: 'Ask the AI assistant' })).toBeHidden();
    await other.goto('/privacy');
    await expect(other.getByRole('heading', { name: 'This page is for patients' })).toBeVisible();
    await expect(other.getByRole('button', { name: 'Allow the assistant' })).toBeHidden();
  });

  async function openAssistant(): Promise<void> {
    await goTo(page, 'Chat');
    await page.getByRole('link', { name: 'AI assistant' }).click();
  }

  async function ask(question: string): Promise<void> {
    await page.getByLabel('Your question').fill(question);
    await page.getByRole('button', { name: 'Send' }).click();
    await expect(page.getByRole('log').getByText(question)).toBeVisible();
  }
});
