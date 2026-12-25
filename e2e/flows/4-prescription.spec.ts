import type { Page } from '@playwright/test';
import { findPatient, newPatient, newPractitioner, openTab, part, type Patient, prescribe, startVisit } from '../clinic';
import { expect, pharmacist, test } from '../people';

const TAKEN = 'nitroglycerin 0.4 MG Sublingual Tablet';
const DANGEROUS = 'sildenafil 50 MG Oral Tablet';
const REASON = 'They stopped the spray last week, and know not to use it again';

test('4 A prescription: two drugs that don’t go together, and one hand-out', async ({ enter }) => {
  const practitioner = await newPractitioner(enter);
  const patient = await newPatient(enter, 'Emil');
  const page = await enter(practitioner.login);
  const prescriptions = part(page, 'Prescriptions');
  await startVisit(page, patient, 'New prescriptions');
  await prescribe(page, TAKEN);
  await expect(prescriptions.getByRole('status').filter({ hasText: `Prescribed: ${TAKEN}` })).toBeVisible();

  const saved = prescriptions.getByRole('listitem').filter({ hasText: `${DANGEROUS}1 tablet when needed` });
  await test.step('the second drug is stopped', async () => {
    await prescribe(page, DANGEROUS, 2);
    const alert = prescriptions.getByRole('alert');
    await expect(alert).toContainText('Not prescribed: these must not be taken together');
    await expect(alert).toContainText('Blood pressure can drop to a life-threatening level.');
    await expect(saved).toBeHidden();
  });

  await test.step('and goes through with a reason', async () => {
    await prescriptions.getByLabel('If you prescribe it anyway: why?').fill(REASON);
    await prescriptions.getByRole('button', { name: 'Prescribe it in spite of the danger' }).click();
    await expect(prescriptions.getByRole('status').filter({ hasText: `Prescribed: ${DANGEROUS}` })).toBeVisible();
    await expect(saved).toContainText(`Prescribed in spite of another drug: ${REASON}`);
  });

  await test.step('the pharmacist reads the reason, and hands it out once with two clicks', async () => {
    const counter = await enter(pharmacist);
    const drug = await openDrug(counter, patient);
    await expect(drug).toContainText(/The first time.*2 refills left/);
    await expect(drug).toContainText(REASON);
    await drug.getByRole('button', { name: `Hand out ${DANGEROUS}` }).dblclick();
    await expect(counter.getByRole('status')).toHaveText(`Handed out: ${DANGEROUS}`);
    await expect(drug).toContainText(/Handed out once before.*2 refills left/);

    // Not only on this page: also when somebody looks again
    await counter.getByRole('button', { name: 'Somebody else' }).click();
    await expect(await openDrug(counter, patient)).toContainText(/Handed out once before.*2 refills left/);
  });

  await test.step('the patient sees the drug, and not the note between professionals', async () => {
    const patientsPage = await enter(patient.login);
    await openTab(patientsPage, 'Prescriptions');
    await expect(patientsPage.getByRole('heading', { name: DANGEROUS })).toBeVisible();
    await expect(patientsPage.getByText(REASON)).toBeHidden();
  });
});

async function openDrug(counter: Page, patient: Patient) {
  await findPatient(counter, patient);
  await counter.getByRole('button', { name: `Show the prescriptions of ${patient.name}` }).click();
  return counter.getByRole('listitem').filter({ has: counter.getByRole('heading', { name: DANGEROUS }) });
}
