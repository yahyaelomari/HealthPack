import type { Page } from '@playwright/test';
import {
  book,
  diagnose,
  findPatient,
  finishVisit,
  goTo,
  measure,
  newPatient,
  newPractitioner,
  openRecord,
  orderAtOnce,
  part,
  type Practitioner,
  prescribe,
  reloadUntil,
  startVisit,
} from '../clinic';
import { reportPotassium } from '../outside';
import { anAdministrator, expect, test } from '../people';
import { tomorrow } from '../times';

const PANEL = 'Basic metabolic 2000 panel - Serum or Plasma';
const DRUG = 'metformin hydrochloride 500 MG Oral Tablet';
const DIAGNOSIS = 'Type 2 diabetes mellitus without complications';

const FACTS = [
  'Patient registered',
  'Appointment booked',
  'Visit started',
  'Measurement recorded',
  'Diagnosis made',
  'Lab test ordered',
  'Drug prescribed',
  'Visit finished',
  'Lab results received',
  'Dangerous lab value reported',
];

test('5 The record: everything on one page, for nobody else, and all of it in the audit log', async ({ enter }) => {
  const practitioner = await newPractitioner(enter, tomorrow());
  const patient = await newPatient(enter, 'Frida');
  const patientsPage = await enter(patient.login);
  const page = await enter(practitioner.login);

  await test.step('an appointment, a visit with everything, and a lab result', async () => {
    await book(patientsPage, practitioner, 'The next check');
    await startVisit(page, patient, 'A check');
    await measure(page, 'Body weight', '71.5');
    await diagnose(page, DIAGNOSIS);
    await orderAtOnce(page, PANEL);
    await prescribe(page, DRUG);
    await expect(page.getByRole('status').filter({ hasText: `Prescribed: ${DRUG}` })).toBeVisible();
    await finishVisit(page);
    await reportPotassium(patient, '6.8');
  });

  await test.step('the practitioner has it on one page', async () => {
    await openRecord(page, patient);
    await expect(page.getByText('Born 17 May 1984')).toBeVisible();
    await expectEverything(page, practitioner);
  });

  await test.step('and the patient sees the same', async () => {
    await goTo(patientsPage, 'Record');
    await expectEverything(patientsPage, practitioner);
  });

  await test.step('for another patient there is no such record', async () => {
    const stranger = await enter((await newPatient(enter, 'Gustav')).login);
    await stranger.goto(`/records/${patient.id}`);
    await expect(stranger.getByRole('alert').filter({ hasText: 'There is no patient with this ID' })).toBeVisible();
    await expect(stranger.getByText(patient.lastName)).toBeHidden();
  });

  await test.step('an administrator finds all of it in the audit log', async () => {
    const office = await enter(anAdministrator());
    await findPatient(office, patient);
    await office.getByRole('link', { name: `What happened to the records of ${patient.name}` }).click();
    await expect(office.getByText(`Only the records of ${patient.name}`)).toBeVisible();
    for (const fact of FACTS) {
      await reloadUntil(office, office.getByRole('rowheader', { name: fact, exact: true }));
    }
    const who = (fact: string) => office.getByRole('row').filter({ hasText: fact });
    await expect(who('Patient registered')).toContainText('You');
    await expect(who('Appointment booked')).toContainText(`Login ${patient.login.id.slice(-8)}`);
    await expect(who('Visit started')).toContainText(`Login ${practitioner.login.id.slice(-8)}`);
    await office.getByRole('button', { name: 'Check now' }).click();
    await expect(office.getByRole('region', { name: 'Is the log complete?' })).toContainText(
      /Nothing was changed or removed\. [\d,]+ entries checked/,
    );
  });
});

async function expectEverything(page: Page, practitioner: Practitioner): Promise<void> {
  const potassium = part(page, 'Lab values').getByRole('listitem').filter({ hasText: 'Potassium' });
  await expect(potassium).toContainText('6.8 mmol/L');
  await expect(potassium).toContainText('Far above normal');
  await expect(part(page, 'Drugs taken now')).toContainText(DRUG);
  await expect(part(page, 'Coming up')).toContainText('The next check');
  await expect(part(page, 'Coming up')).toContainText(practitioner.name);
  const happened = part(page, 'What happened lately');
  await expect(happened).toContainText('Visit: at the clinic');
  await expect(happened).toContainText('71.5 kg');
  await expect(happened).toContainText(`Diagnosis: ${DIAGNOSIS}`);
  await expect(happened).toContainText(`Lab report: ${PANEL}`);
  await expect(happened).toContainText('A value is dangerous');
}
