import type { components, paths } from '@/api/document';
import { moneyIn } from '@/lib/money';
import { settings } from '@/lib/settings';
import { shown } from './billing';
import { pdfOf } from './pdf';
import { asked, type Call, found, only, own, pageOf, Refusal, service } from './routes';
import { clockIn, later } from './seed';
import { idOf, type World } from './world';

type Kind = components['schemas']['DocumentResponse']['type'];

export interface Paper {
  id: string;
  type: Kind;
  patientId: string;
  title: string;
  createdAt: string;
  lines: string[];
}

const inWords = moneyIn('en-GB');

const DIGITS: Record<Kind, string> = { APPOINTMENT_CONFIRMATION: 'd1', LAB_REPORT: 'd2', PRESCRIPTION: 'd3', INVOICE: 'd4', RECEIPT: 'd5' };

/** The ID of the paper about something. */
export const documentOf = (type: Kind, id: string) => DIGITS[type] + id.slice(2);

const { routes, on, onForgotten } = service<paths>();
const file = service<{
  '/preview/documents/{id}': { get: { responses: { 200: { content: { json: Paper } } } } };
}>();
export { file, routes as documents };

on('get', '/api/v1/documents', (call) => {
  only(call, 'PATIENT');
  const patientId = asked(call, 'patientId');
  own(call, patientId);
  const theirs = papersIn(call.world)
    .filter((one) => one.patientId === patientId)
    .map((one) => ({ id: one.id, type: one.type, pageCount: 1, sizeBytes: pdfOf(one).length, signed: false, createdAt: one.createdAt }));
  return pageOf(call, theirs, 'createdAt,desc', 'id,desc');
});
on('get', '/api/v1/documents/jobs', (call) => {
  only(call, 'ADMIN');
  const wanted = call.query.get('status');
  const jobs = papersIn(call.world)
    .filter(({ createdAt }) => createdAt <= call.now)
    .map(({ id, type, patientId, createdAt }) => {
      const status = stateOf(id, createdAt, call.now);
      const attempts = ATTEMPTS[status];
      return { id, type, patientId, status, attempts, correlationId: null, createdAt, updatedAt: later(createdAt, attempts * WRITING) };
    });
  return pageOf(call, wanted ? jobs.filter(({ status }) => status === wanted) : jobs, 'createdAt,desc', 'id,desc');
});
onForgotten('post', '/api/v1/documents/{id}/link', (call) => ({
  url: `${settings().appUrl}/preview/documents/${paperOf(call).id}`,
  expiresAt: call.now,
}));
file.on('get', '/preview/documents/{id}', paperOf);

/** How long it takes to write one. */
const WRITING = 2_000;
/** document-service gives up after the fourth try. */
const ATTEMPTS = { PENDING: 0, COMPLETE: 1, FAILED: 4 };
/** The lab report of Elena Petrova, so that an administrator sees one that could not be made. */
const NOT_MADE = documentOf('LAB_REPORT', idOf('12', 7));

function stateOf(id: string, createdAt: string, now: string): keyof typeof ATTEMPTS {
  if (id === NOT_MADE) {
    return 'FAILED';
  }
  return later(createdAt, WRITING) > now ? 'PENDING' : 'COMPLETE';
}

function paperOf(call: Call): Paper {
  only(call, 'PATIENT');
  const paper = papersIn(call.world).find(({ id }) => id === call.part('id'));
  if (!paper || paper.patientId !== call.who.patientId) {
    throw new Refusal(404, `No document found with id ${call.part('id')}`);
  }
  return paper;
}

/** What document-service would have written until now. The text is made here, so that nothing has to be stored. */
function papersIn(world: World): Paper[] {
  const times = clockIn(world.zone);
  const at = (instant: string) => `${times.day(instant)} at ${times.time(instant)}`;
  const practitioner = (id: string) => found(world.practitioners, id, 'practitioner').fullName;
  const paper = (type: Kind, id: string, patientId: string, createdAt: string, title: string, lines: string[]): Paper => {
    const { fullName, mrn } = found(world.patients, patientId, 'patient');
    return { id: documentOf(type, id), type, patientId, createdAt, title, lines: [`Patient: ${fullName}, ${mrn}`, '', ...lines] };
  };
  return [
    ...world.appointments
      .filter((one) => one.status === 'CONFIRMED' || one.status === 'COMPLETED')
      .map((one) =>
        paper('APPOINTMENT_CONFIRMATION', one.id, one.patientId, one.updatedAt, 'Appointment confirmation', [
          `When: ${at(one.slotStart)}`,
          `With: ${practitioner(one.practitionerId)}`,
          ...(one.reason ? [`Reason: ${one.reason}`] : []),
        ]),
      ),
    ...world.labOrders
      .filter((one) => one.status === 'RESULTED')
      .map((one) => {
        const results = world.labResults.filter(({ labOrderId }) => labOrderId === one.id);
        return paper('LAB_REPORT', one.id, one.patientId, results[0]?.measuredAt ?? one.orderedAt, 'Lab report', [
          one.display,
          `Ordered by ${practitioner(one.practitionerId)}, ${at(one.orderedAt)}`,
          '',
          ...results.flatMap(({ display, value, unit, referenceLow, referenceHigh }) => [
            `${display} ${value} ${unit}`,
            ...(referenceLow === null ? [] : [`     Normal: ${referenceLow} to ${referenceHigh}`]),
          ]),
        ]);
      }),
    ...world.prescriptions.map((one) =>
      paper('PRESCRIPTION', one.id, one.patientId, one.issuedAt, 'Prescription', [
        one.display,
        one.dosage,
        `Quantity: ${one.quantity}, for ${one.daysSupply} days. Refills: ${one.refills}`,
        '',
        `${practitioner(one.practitionerId)}, ${at(one.issuedAt)}`,
      ]),
    ),
    ...world.invoices.flatMap((one) => {
      if (one.status === 'DRAFT' || one.issuedOn === null) {
        return [];
      }
      const { lines, total, amountDue } = shown(one);
      const issued = paper('INVOICE', one.id, one.patientId, times.startOf(one.issuedOn), `Invoice ${one.number}`, [
        ...lines.map((line) => `${line.quantity} x ${line.description}: ${inWords(line.total)}`),
        '',
        `Total: ${inWords(total)}`,
        `To pay: ${inWords(amountDue)}`,
      ]);
      const payment = world.payments.find(({ invoiceId, status }) => invoiceId === one.id && status === 'PAID');
      if (!payment?.paidAt) {
        return [issued];
      }
      const receipt = [`Paid: ${inWords(payment.amount)}`, `When: ${at(payment.paidAt)}`];
      return [issued, paper('RECEIPT', one.id, one.patientId, payment.paidAt, `Receipt for invoice ${one.number}`, receipt)];
    }),
  ];
}
