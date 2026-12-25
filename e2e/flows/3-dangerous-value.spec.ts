import {
  expectPdf,
  goTo,
  newPatient,
  newPractitioner,
  openTab,
  orderPanelAtOnce,
  PANEL,
  part,
  startVisit,
} from '../clinic';
import { expectMail, reportPotassium } from '../outside';
import { expect, test } from '../people';

test('3 A dangerous lab value: everybody who has a page open sees it at once', async ({ enter }) => {
  const practitioner = await newPractitioner(enter);
  const patient = await newPatient(enter, 'David');
  const page = await enter(practitioner.login);
  await startVisit(page, patient, 'Weak and dizzy');

  const patientsPage = await enter(patient.login);
  await test.step('the patient has their record open', async () => {
    const listening = patientsPage.waitForResponse(/\/records\/.*\/changes$/);
    await goTo(patientsPage, 'My record');
    expect((await listening).status()).toBe(200);
    await expect(part(patientsPage, 'Lab values')).toContainText('Nothing was measured yet.');
  });

  await orderPanelAtOnce(page);
  // Any page will do, also one that has nothing to do with this patient
  await goTo(page, 'Chat');
  await test.step('the laboratory reports the result', () => reportPotassium(patient, '6.9'));

  await test.step('the practitioner sees the alert without loading a page, and confirms it', async () => {
    const alert = page.getByRole('alert').filter({ hasText: `Dangerous lab result: ${patient.name}` });
    await expect(alert).toContainText('Potassium');
    await expect(alert).toContainText('6.9 mmol/L, far above normal');
    await alert.getByRole('link', { name: 'Open the result' }).click();
    await expect(page.getByRole('heading', { name: PANEL.name })).toBeVisible();
    await expect(page.getByText(`For ${patient.name}`)).toBeVisible();
    await alert.getByRole('button', { name: 'I have seen it' }).click();
    await expect(alert).toBeHidden();
    await expectMail(practitioner.email, 'A dangerous lab value needs you now');
  });

  await test.step('the patient’s open record shows it without loading it again', async () => {
    await expect(patientsPage.getByRole('status')).toHaveText(/^New since you opened this page: .*lab values/);
    const values = part(patientsPage, 'Lab values');
    await expect(values.getByRole('listitem').filter({ hasText: 'Potassium' })).toContainText('6.9 mmol/L');
    await expect(values).toContainText('Far above normal');
  });

  await test.step('and they find the report, on the page and as a PDF', async () => {
    await openTab(patientsPage, 'Lab results');
    await patientsPage.getByRole('link', { name: `See the values of ${PANEL.name}` }).click();
    await expect(patientsPage.getByRole('heading', { name: 'A value here needs attention quickly' })).toBeVisible();
    const values = patientsPage.getByRole('list', { name: 'Values' }).getByRole('listitem');
    await expect(values.filter({ hasText: 'Potassium' })).toContainText('Normal: 3.5 to 5.1');
    await expectPdf(patientsPage, 'Lab report');
  });
});
