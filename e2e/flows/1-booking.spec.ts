import {
  book,
  expectPdf,
  freeTimes,
  goTo,
  newPatient,
  newPractitioner,
  openWeekOf,
  reloadUntil,
  wantMessagesAtNight,
} from '../clinic';
import { expectMail } from '../outside';
import { expect, test } from '../people';
import { tomorrow } from '../times';

test('1 Booking: a time belongs to one patient, with an email and a PDF', async ({ enter }) => {
  const practitioner = await newPractitioner(enter, tomorrow());
  const [ada, ben] = [await newPatient(enter, 'Ada'), await newPatient(enter, 'Ben')];
  const [adasPage, bensPage] = [await enter(ada.login), await enter(ben.login)];

  await wantMessagesAtNight(adasPage);

  await openWeekOf(bensPage, practitioner);
  const time = await test.step('the first patient books', () => book(adasPage, practitioner, 'A cough at night'));

  await test.step('the second one still sees that time, and can’t take it', async () => {
    const taken = freeTimes(bensPage).and(bensPage.getByRole('button', { name: time, exact: true }));
    await taken.click();
    await expect(bensPage.getByRole('alert').filter({ hasText: 'no longer available' })).toBeVisible();
    await expect(taken).toBeHidden();
    await expect(freeTimes(bensPage).first()).toBeVisible();
  });

  await test.step('the practitioner finds it in their day and confirms it', async () => {
    const page = await enter(practitioner.login);
    await page.getByRole('link', { name: 'Day after' }).click();
    const row = page.getByRole('row').filter({ hasText: ada.name });
    await expect(row).toContainText('A cough at night');
    await row.getByRole('button', { name: 'Confirm' }).click();
    await expect(row).toContainText('Confirmed');
    await expect(page.getByText(ben.name)).toBeHidden();
  });

  await test.step('the patient sees that, and has an email', async () => {
    await goTo(adasPage, 'Appointments');
    const slip = adasPage.getByRole('article').filter({ hasText: practitioner.name });
    await reloadUntil(adasPage, slip.getByText('Confirmed'));
    await expectMail(ada.email, 'Your appointment is booked');
  });

  await test.step('and the confirmation as a PDF', () => expectPdf(adasPage, 'Appointment confirmation'));
});
