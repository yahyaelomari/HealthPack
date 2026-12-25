import {
  book,
  expectPdf,
  freeTimes,
  goTo,
  inTheDay,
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
    await expect(bensPage.getByRole('alert').filter({ hasText: 'This time is no longer free.' })).toBeVisible();
    await expect(taken).toBeHidden();
    await expect(freeTimes(bensPage).first()).toBeVisible();
  });

  await test.step('the practitioner finds it in their day and confirms it', async () => {
    const page = await enter(practitioner.login);
    await page.getByRole('link', { name: 'Day after' }).click();
    const row = inTheDay(page, ada);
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

test('1 Booking in Arabic: from right to left, and the clinic still reads it in English', async ({ enter }) => {
  const practitioner = await newPractitioner(enter, tomorrow());
  const patient = await newPatient(enter, 'Samira');
  const page = await enter(patient.login, 'ar');
  await expect(page.locator('html')).toHaveAttribute('lang', 'ar');
  await expect(page.locator('html')).toHaveAttribute('dir', 'rtl');

  await test.step('the patient books', async () => {
    await page.getByRole('navigation', { name: 'كل الأقسام' }).getByRole('link', { name: /^حجز موعد/ }).click();
    await page.getByRole('link', { name: `عرض الأوقات المتاحة لدى ${practitioner.name}` }).click();
    await page.getByRole('button', { name: / على الساعة \d+:\d\d$/ }).first().click();
    await page.getByRole('dialog').getByLabel('ما موضوع الزيارة؟').fill('سعال في الليل');
    await page.getByRole('dialog').getByRole('button', { name: 'حجز هذا الوقت' }).click();
    await expect(page.getByRole('heading', { name: 'تم حجز موعدك' })).toBeVisible();
    await expect(page.getByRole('main')).toContainText('في انتظار تأكيد العيادة');
  });

  await test.step('and the practitioner finds it, with the words as the patient wrote them', async () => {
    const day = await enter(practitioner.login);
    await day.getByRole('link', { name: 'Day after' }).click();
    await expect(inTheDay(day, patient)).toContainText('سعال في الليل');
  });
});
