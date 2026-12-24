import {
  book,
  findPatient,
  goTo,
  newPatient,
  newPractitioner,
  openRecord,
  part,
  reloadUntil,
  wantMessagesAtNight,
} from '../clinic';
import { expectMail, mailTo } from '../outside';
import { anAdministrator, expect, test } from '../people';
import { today, tomorrow } from '../times';

test('7 A death: the coming appointments are cancelled, and nothing new can begin', async ({ enter }) => {
  const practitioner = await newPractitioner(enter, tomorrow());
  const patient = await newPatient(enter, 'Karl');
  const patientsPage = await enter(patient.login);
  await wantMessagesAtNight(patientsPage);
  await book(patientsPage, practitioner, 'The yearly check');
  await expectMail(patient.email, 'Your appointment is booked');
  const page = await enter(practitioner.login);

  await test.step('the practitioner records it', async () => {
    await openRecord(page, patient);
    await expect(part(page, 'Coming up')).toContainText('The yearly check');
    await page.getByText('Record a death').click();
    await page.getByLabel('Date of death').fill(today());
    await page.getByRole('button', { name: 'Record the death' }).click();
    await expect(page.getByText(/^Died on .* Nothing new can be recorded\.$/)).toBeVisible();
  });

  await test.step('the appointment goes away while the page is open', async () => {
    await expect(part(page, 'Coming up')).toContainText('No appointment.');
  });

  await test.step('no visit can be started, not even by its address', async () => {
    await expect(page.getByRole('link', { name: 'Start a visit' })).toBeHidden();
    await page.goto(`/visits/new?patient=${patient.id}`);
    await page.getByRole('button', { name: 'Start the visit' }).click();
    await expect(page.getByRole('alert').filter({ hasText: 'is no longer active' })).toBeVisible();
  });

  await test.step('the day says why it is cancelled, and the family got no email about it', async () => {
    await goTo(page, 'Today');
    await page.getByRole('link', { name: 'Day after' }).click();
    const row = page.getByRole('row').filter({ hasText: patient.name });
    await expect(row).toBeVisible();
    await reloadUntil(page, row.filter({ hasText: 'Cancelled: The patient has died' }));
    expect(await mailTo(patient.email)).toEqual(['Your appointment is booked']);
  });
});

test('7 A closed record: an administrator closes it, and opens it again', async ({ enter }) => {
  const practitioner = await newPractitioner(enter);
  const patient = await newPatient(enter, 'Lena');
  const office = await enter(anAdministrator());
  await findPatient(office, patient);
  await office.getByRole('link', { name: `Contact details of ${patient.name}` }).click();

  const page = await enter(practitioner.login);
  await test.step('closed: it can be read, and nothing can begin', async () => {
    await office.getByText('Close this record').click();
    await office.getByRole('button', { name: 'Close the record' }).click();
    await expect(office.getByText('Open this record again')).toBeVisible();
    await openRecord(page, patient);
    await expect(page.getByText('This record is closed. Nothing new can be recorded.')).toBeVisible();
    await expect(page.getByRole('link', { name: 'Start a visit' })).toBeHidden();
  });

  await test.step('and open again', async () => {
    await office.getByText('Open this record again').click();
    await office.getByRole('button', { name: 'Open the record' }).click();
    await expect(office.getByText('Close this record')).toBeVisible();
    await reloadUntil(page, page.getByRole('link', { name: 'Start a visit' }));
  });
});
