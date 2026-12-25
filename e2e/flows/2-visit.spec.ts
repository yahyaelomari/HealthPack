import { book, diagnose, finishVisit, goTo, inTheDay, measure, newPatient, newPractitioner, part, reloadUntil } from '../clinic';
import { expect, test } from '../people';
import { verySoon } from '../times';

test('2 A visit: from the appointment to the patient’s record', async ({ enter }) => {
  // It waits until the appointment begins, because a visit can't be started before
  test.setTimeout(12 * 60_000);
  const { hours, on } = verySoon();
  const practitioner = await newPractitioner(enter, hours);
  const patient = await newPatient(enter, 'Clara');
  const patientsPage = await enter(patient.login);
  await book(patientsPage, practitioner, 'A sore throat');

  const page = await enter(practitioner.login);
  await page.goto(`/today?day=${on}`); // shortly before midnight, that is tomorrow
  const row = inTheDay(page, patient);
  await test.step('the practitioner confirms the appointment', async () => {
    await row.getByRole('button', { name: 'Confirm' }).click();
    // It is the only one of the day, so it is the next one, or it has begun already
    await expect(row).toContainText(/Next|Now/);
  });

  await test.step('and starts the visit when the time has come', async () => {
    const visit = row.getByRole('link', { name: 'Visit' });
    await reloadUntil(page, visit, 9 * 60_000);
    await visit.click();
    // What the patient wrote is there already
    await expect(page.getByLabel('Why', { exact: true })).toHaveValue('A sore throat');
    await page.getByRole('button', { name: 'Start the visit' }).click();
    await expect(page.getByText('Going on now')).toBeVisible();
  });

  await test.step('a measurement, a diagnosis, and the end', async () => {
    await measure(page, 'Body temperature', '38.6');
    await diagnose(page, 'Acute pharyngitis, unspecified');
    await finishVisit(page);
    await expect(row).toContainText('Done');
  });

  await test.step('the patient finds all of it in their record', async () => {
    await goTo(patientsPage, 'My record');
    const happened = part(patientsPage, 'What happened lately');
    await expect(happened).toContainText(`with ${practitioner.name}`);
    await expect(happened).toContainText('Body temperature');
    await expect(happened).toContainText('38.6 °C');
    await expect(happened).toContainText('Diagnosis: Acute pharyngitis, unspecified');
  });
});
