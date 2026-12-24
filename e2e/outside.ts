import { randomUUID } from 'node:crypto';
import { expect } from '@playwright/test';
import type { Patient } from './clinic';

/** The computers around the clinic: the one of a laboratory, and the mailbox where every email of the setup ends. */

const REALM = 'https://id.healthpack.test/realms/healthpack';
const PUBLIC = 'https://healthpack.test/api/v1';
const MAILBOX = 'http://mail:8025/api/v1';

/** code, unit, normal range and value of what a basic metabolic panel measures. */
type Measured = [code: string, unit: string, normal: string, value: string];

/** The laboratory looks what waits, measures the blood of this patient, and reports it as HL7. */
export async function reportPotassium(patient: Patient, potassium: string): Promise<void> {
  const authorization = `Bearer ${await laboratoryToken()}`;
  const list = await fetch(`${PUBLIC}/lab-orders/waiting?size=100`, { headers: { authorization } });
  expect(list.status, 'the laboratory asks what waits').toBe(200);
  const { content } = (await list.json()) as { content: { id: string; patientId: string; code: string }[] };
  const order = content.find(({ patientId }) => patientId === patient.id);
  if (!order) {
    throw new Error('The order isn’t on the list of the laboratory');
  }
  const answer = await fetch(`${PUBLIC}/lab-results/hl7`, {
    method: 'POST',
    headers: { authorization, 'content-type': 'application/hl7-v2' },
    body: message(order, [
      ['2823-3', 'mmol/L', '3.5-5.1', potassium],
      ['2951-2', 'mmol/L', '136-145', '141'],
      ['2345-7', 'mg/dL', '70-99', '91'],
    ]),
  });
  expect(answer.status, 'the laboratory reports the result').toBe(200);
  expect(await answer.text(), 'everything is in the record').toContain('MSA|AA');
}

async function laboratoryToken(): Promise<string> {
  const answer = await fetch(`${REALM}/protocol/openid-connect/token`, {
    method: 'POST',
    body: new URLSearchParams({
      grant_type: 'client_credentials',
      client_id: 'healthpack-laboratory',
      client_secret: process.env['LABORATORY_SECRET'] ?? '',
    }),
  });
  expect(answer.status, 'the laboratory logs in').toBe(200);
  return ((await answer.json()) as { access_token: string }).access_token;
}

/** docs/lab-results.md explains the fields. */
function message({ id, patientId, code }: { id: string; patientId: string; code: string }, values: Measured[]): string {
  const now = `${new Date().toISOString().replace(/\D/g, '').slice(0, 14)}+0000`;
  return [
    `MSH|^~\\&|LIS|TESTLAB|LAB-SERVICE|HEALTHPACK|${now}||ORU^R01^ORU_R01|${randomUUID()}|P|2.5.1`,
    `PID|1||${patientId}^^^HEALTHPACK`,
    `OBR|1|${id}||${code}^^LN|||${now}|||||||||||||||${now}|||F`,
    ...values.map(
      ([test, unit, normal, value], index) =>
        `OBX|${index + 1}|NM|${test}^^LN||${value}|${unit}|${normal}||||F|||${now}`,
    ),
    '',
  ].join('\r');
}

/** The subjects of what somebody got. */
export async function mailTo(address: string): Promise<string[]> {
  const answer = await fetch(`${MAILBOX}/search?query=${encodeURIComponent(`to:"${address}"`)}`);
  const { messages } = (await answer.json()) as { messages: { Subject: string }[] };
  return messages.map(({ Subject }) => Subject);
}

export async function expectMail(address: string, subject: string): Promise<void> {
  await expect.poll(() => mailTo(address), { message: `an email to ${address}`, timeout: 60_000 }).toContain(subject);
}
