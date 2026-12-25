import type { components, paths } from '@/api/billing';
import { plusDays } from '@/lib/times';
import { type Call, found, only, own, pageOf, reasonIn, Refusal, service } from './routes';
import { clockIn } from './seed';
import { type Claim, type Encounter, type Invoice, newId, type Payment, type World } from './world';

type Schemas = components['schemas'];

const DAYS_TO_PAY = 30;

const PRICES: [code: string, description: string, cents: number, visitType?: Encounter['type']][] = [
  ['VISIT-AMB', 'Visit at the clinic', 6500, 'AMBULATORY'],
  ['VISIT-EMR', 'Emergency visit', 19000, 'EMERGENCY'],
  ['VISIT-INP', 'Stay at the clinic, for a day', 42000, 'INPATIENT'],
  ['VISIT-VIR', 'Video visit', 4500, 'VIRTUAL'],
  ['LAB-DRAW', 'Taking a blood sample', 1200],
  ['LAB-BASIC', 'Basic blood test', 2800],
  ['LAB-FULL', 'Full blood test', 5400],
  ['LAB-URINE', 'Urine test', 1500],
  ['IMG-XRAY', 'X-ray of one part of the body', 7800],
  ['IMG-ULTRA', 'Ultrasound', 9600],
  ['ECG', 'Recording of the heartbeat', 4200],
  ['INJECTION', 'Injection', 1800],
  ['VACCINE', 'Vaccination', 3500],
  ['WOUND-CARE', 'Cleaning and dressing a wound', 3900],
  ['REPORT', 'Written medical report', 2500],
];

const { routes, on } = service<paths>();
/** The page that stands in for Stripe tells what happened there. No real API has this. */
const pretend = service<{
  '/preview/payments/{id}/pay': { post: { responses: { 200: { content: { json: Payment } } } } };
}>();
export { pretend, routes as billing };

on('get', '/api/v1/invoices', (call) => {
  only(call, 'PATIENT', 'ADMIN');
  const { query, world } = call;
  const patientId = query.get('patientId');
  if (patientId || call.who.role !== 'ADMIN') {
    own(call, patientId ?? '');
  }
  const statuses = query.getAll('status');
  const wanted = world.invoices.filter(
    (one) =>
      (!patientId || one.patientId === patientId) &&
      (statuses.length === 0 || statuses.includes(one.status)) &&
      (call.who.role === 'ADMIN' || one.status !== 'DRAFT'),
  );
  return pageOf(call, wanted.map(shown), 'createdAt,desc');
});
on('get', '/api/v1/invoices/prices', (call) => {
  only(call, 'ADMIN');
  const prices = PRICES.map(([code, description, cents, visitType = null]) => ({
    code,
    description,
    unitPrice: euros(cents),
    visitType,
  }));
  return pageOf(call, prices, 'code');
});
on('get', '/api/v1/invoices/{id}', (call) => shown(invoiceOf(call)));

on('post', '/api/v1/invoices/{id}/lines', (call, { code, quantity }) => {
  const invoice = draftOf(call);
  if (!PRICES.some(([known]) => known === code) || !(quantity >= 1)) {
    throw new Refusal(400, PRICES.some(([known]) => known === code) ? 'quantity: must be greater than 0' : `The price list has no ${code}`);
  }
  invoice.lines.push({ id: newId(call.world), code, quantity });
  return shown(invoice);
});
on('delete', '/api/v1/invoices/{id}/lines/{lineId}', (call) => {
  const invoice = draftOf(call);
  const { id } = found(invoice.lines, call.part('lineId'), 'line');
  invoice.lines = invoice.lines.filter((line) => line.id !== id);
  return shown(invoice);
});

on('post', '/api/v1/invoices/{id}/issue', (call) => {
  const invoice = draftOf(call);
  if (invoice.lines.length === 0) {
    throw new Refusal(409, `Invoice ${invoice.id} has no lines, so there is nothing to pay`);
  }
  const { world, now } = call;
  const today = clockIn(world.zone).isoDay(now);
  const year = today.slice(0, 4);
  const last = Math.max(0, ...world.invoices.filter(({ number }) => number?.startsWith(year)).map(({ number }) => Number(number?.slice(5))));
  const number = `${year}-${String(last + 1).padStart(6, '0')}`;
  return shown(Object.assign(invoice, { status: 'ISSUED', number, issuedOn: today, dueOn: plusDays(today, DAYS_TO_PAY) }));
});

on('post', '/api/v1/invoices/{id}/void', (call, body) => {
  only(call, 'ADMIN');
  const invoice = invoiceOf(call);
  if (invoice.status === 'PAID' || invoice.status === 'VOID') {
    throw new Refusal(409, `Invoice ${invoice.id} is ${invoice.status} and can't be made void`);
  }
  requireNoClaim(call.world, invoice);
  return shown(Object.assign(invoice, { status: 'VOID', voidReason: reasonIn(body) }));
});

on('get', '/api/v1/invoices/{id}/payments', (call) => {
  const { id } = invoiceOf(call);
  return pageOf(call, call.world.payments.filter((one) => one.invoiceId === id), 'startedAt,desc');
});
on('get', '/api/v1/payments', (call) => {
  only(call, 'ADMIN');
  const statuses = call.query.getAll('status');
  return pageOf(call, call.world.payments.filter((one) => statuses.includes(one.status)), 'startedAt,desc');
});

on('post', '/api/v1/invoices/{id}/payments', (call) => {
  only(call, 'PATIENT');
  const { world, now } = call;
  const invoice = invoiceOf(call);
  requireIssued(invoice);
  requireNoClaim(world, invoice);
  // Asked twice, it is the same page again
  let payment = world.payments.find((one) => one.invoiceId === invoice.id && one.status === 'STARTED');
  if (!payment) {
    const id = newId(world);
    payment = { id, invoiceId: invoice.id, status: 'STARTED', amount: shown(invoice).amountDue, sessionId: `preview_${id}`, startedAt: now, paidAt: null };
    world.payments.push(payment);
  }
  return { paymentId: payment.id, url: `/preview/pay/${payment.id}?${new URLSearchParams({ invoice: invoice.id })}` };
});

pretend.on('post', '/preview/payments/{id}/pay', (call) => {
  only(call, 'PATIENT');
  const { world, now } = call;
  const payment = found(world.payments, call.part('id'), 'payment');
  const invoice = found(world.invoices, payment.invoiceId, 'invoice');
  own(call, invoice.patientId);
  if (payment.status !== 'STARTED' || invoice.status !== 'ISSUED') {
    throw new Refusal(409, `Invoice ${invoice.id} is ${invoice.status}, so there is nothing to pay`);
  }
  invoice.status = 'PAID';
  world.facts.push({ at: now, type: 'invoice.paid', subject: invoice.id, patientId: invoice.patientId, actor: null });
  return Object.assign(payment, { status: 'PAID', paidAt: now });
});

on('get', '/api/v1/invoices/{id}/claims', (call) => {
  const { id } = invoiceOf(call);
  return pageOf(call, call.world.claims.filter((one) => one.invoiceId === id), 'submittedAt,desc');
});
on('post', '/api/v1/invoices/{id}/claims', (call, { insurer, memberNumber }) => {
  only(call, 'ADMIN');
  const { world, now } = call;
  const invoice = invoiceOf(call);
  requireIssued(invoice);
  requireNoClaim(world, invoice);
  if (insurer === '' || memberNumber === '') {
    throw new Refusal(400, `${insurer === '' ? 'insurer' : 'memberNumber'}: must not be blank`);
  }
  const claim: Claim = {
    id: newId(world),
    invoiceId: invoice.id,
    status: 'OPEN',
    insurer,
    memberNumber,
    coveredCents: null,
    reason: null,
    submittedAt: now,
    answeredAt: null,
  };
  world.claims.push(claim);
  return claim;
});
on('post', '/api/v1/claims/{id}/answer', (call, { decision, coveredCents = null, reason = null }) => {
  only(call, 'ADMIN');
  const { world, now } = call;
  const claim = found(world.claims, call.part('id'), 'claim');
  if (claim.status !== 'OPEN') {
    throw new Refusal(409, `Claim ${claim.id} is ${claim.status}, so it has its answer already`);
  }
  const invoice = found(world.invoices, claim.invoiceId, 'invoice');
  if (decision === 'ACCEPTED') {
    const due = shown(invoice).amountDue.cents;
    if (coveredCents === null || !(coveredCents > 0)) {
      throw new Refusal(400, 'coveredCents: must be greater than or equal to 1');
    }
    invoice.coveredCents += Math.min(coveredCents, due);
    if (coveredCents >= due) {
      invoice.status = 'PAID';
    }
  }
  return Object.assign(claim, { status: decision, coveredCents, reason, answeredAt: now });
});

/** In the real system billing-service hears of a finished visit through Kafka. */
export function draftInvoice(world: World, visit: Encounter, now: string): void {
  const code = PRICES.find(([, , , type]) => type === visit.type)?.[0] ?? 'VISIT-AMB';
  world.invoices.push({
    id: newId(world),
    number: null,
    encounterId: visit.id,
    patientId: visit.patientId,
    status: 'DRAFT',
    lines: [{ id: newId(world), code, quantity: 1 }],
    coveredCents: 0,
    issuedOn: null,
    dueOn: null,
    voidReason: null,
    createdAt: now,
  });
}

const euros = (cents: number): Schemas['Money'] => ({ cents, currency: 'EUR' });

export function shown({ lines, coveredCents, ...invoice }: Invoice): Schemas['InvoiceResponse'] {
  const priced = lines.map(({ id, code, quantity }) => {
    const [, description = code, cents = 0] = PRICES.find(([known]) => known === code) ?? [];
    return { id, code, description, quantity, unitPrice: euros(cents), total: euros(cents * quantity) };
  });
  const total = priced.reduce((sum, line) => sum + line.total.cents, 0);
  return { ...invoice, lines: priced, total: euros(total), covered: euros(coveredCents), amountDue: euros(total - coveredCents) };
}

function invoiceOf(call: Call): Invoice {
  only(call, 'PATIENT', 'ADMIN');
  const invoice = found(call.world.invoices, call.part('id'), 'invoice');
  own(call, invoice.patientId);
  if (invoice.status === 'DRAFT') {
    only(call, 'ADMIN');
  }
  return invoice;
}

function draftOf(call: Call): Invoice {
  only(call, 'ADMIN');
  const invoice = invoiceOf(call);
  if (invoice.status !== 'DRAFT') {
    throw new Refusal(409, `Invoice ${invoice.id} is ${invoice.status}, only a draft can be changed`);
  }
  return invoice;
}

function requireIssued({ id, status }: Invoice): void {
  if (status !== 'ISSUED') {
    throw new Refusal(409, `Invoice ${id} is ${status}, so there is nothing to pay`);
  }
}

function requireNoClaim(world: World, { id }: Invoice): void {
  if (world.claims.some((one) => one.invoiceId === id && one.status === 'OPEN')) {
    throw new Refusal(409, `Invoice ${id} has a claim already that waits for its answer`);
  }
}
