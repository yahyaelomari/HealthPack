import type { paths } from '@/api/lab';
import { known, openVisit } from './clinical';
import { asked, type Call, found, only, own, pageOf, reasonIn, Refusal, service } from './routes';
import { changed } from './scheduling';
import { coded, later } from './seed';
import { idAfter, isMade, type LabOrder, type LabResult, newId, type World } from './world';

/** A real laboratory takes hours. Nobody would wait for that here. */
export const LABORATORY_TAKES = 30_000;

/** What the laboratory does first. */
const URGENCY: LabOrder['priority'][] = ['STAT', 'URGENT', 'ROUTINE'];

const { routes, on } = service<paths>();
export { routes as laboratory };

on('get', '/api/v1/lab-orders', (call) => {
  only(call, 'PATIENT', 'PRACTITIONER');
  const patientId = asked(call, 'patientId');
  own(call, patientId);
  return pageOf(call, call.world.labOrders.filter((one) => one.patientId === patientId), 'orderedAt,desc', 'id,desc');
});
// Before the one below, which would take "waiting" for an ID
on('get', '/api/v1/lab-orders/waiting', (call) => {
  only(call, 'PRACTITIONER');
  const waiting = call.world.labOrders
    .filter(({ status }) => status === 'ORDERED')
    .toSorted((a, b) => URGENCY.indexOf(a.priority) - URGENCY.indexOf(b.priority) || a.orderedAt.localeCompare(b.orderedAt));
  const { content, page } = pageOf(call, waiting);
  return {
    content: content.map(({ id, patientId, code, display, priority, orderedAt }) => ({
      id,
      patientId,
      code,
      display,
      priority,
      orderedAt,
    })),
    page,
  };
});
on('get', '/api/v1/lab-orders/{id}', orderOf);
on('get', '/api/v1/lab-orders/{id}/results', (call) => {
  const { id } = orderOf(call);
  return call.world.labResults.filter((one) => one.labOrderId === id);
});
on('get', '/api/v1/lab-results', (call) => {
  only(call, 'PATIENT', 'PRACTITIONER');
  const patientId = asked(call, 'patientId');
  own(call, patientId);
  const code = call.query.get('code');
  return pageOf(call, resultsOf(call.world, patientId).filter((one) => !code || one.code === code), 'measuredAt,desc', 'id,desc');
});

on('post', '/api/v1/lab-orders', (call, { encounterId, code, priority }) => {
  const visit = openVisit(call, encounterId);
  const { world, now } = call;
  const display = known(code);
  if (world.labOrders.some((one) => one.encounterId === encounterId && one.code === code && one.status === 'ORDERED')) {
    throw new Refusal(409, `Test ${code} is already ordered in this visit and waits for its result`);
  }
  const order: LabOrder = {
    id: newId(world),
    encounterId,
    patientId: visit.patientId,
    practitionerId: visit.practitionerId,
    code,
    display,
    priority,
    status: 'ORDERED',
    orderedAt: now,
    cancelReason: null,
    version: 0,
  };
  world.labOrders.push(order);
  return order;
});

on('post', '/api/v1/lab-orders/{id}/cancel', (call, body) => {
  only(call, 'PRACTITIONER');
  const order = orderOf(call);
  if (order.status !== 'ORDERED') {
    throw new Refusal(409, `Lab order ${order.id} is ${order.status} and can't be cancelled`);
  }
  return changed(order, call.now, { status: 'CANCELLED', cancelReason: reasonIn(body) });
});

function orderOf(call: Call): LabOrder {
  only(call, 'PATIENT', 'PRACTITIONER');
  const order = found(call.world.labOrders, call.part('id'), 'lab order');
  own(call, order.patientId);
  return order;
}

export function resultsOf(world: World, patientId: string): LabResult[] {
  const orders = new Set(world.labOrders.filter((one) => one.patientId === patientId).map(({ id }) => id));
  return world.labResults.filter(({ labOrderId }) => orders.has(labOrderId));
}

const POTASSIUM = '2823-3';

/** What a laboratory measures: the normal range, what it finds here, and from where on it is dangerous. */
const MEASURES: Record<string, [low: number, high: number, finds: number, dangerousFrom?: number]> = {
  '718-7': [12, 15.5, 13.4],
  '4544-3': [36, 46, 40.2],
  '6690-2': [4, 11, 6.8],
  '789-8': [3.8, 5.2, 4.5],
  '777-3': [150, 400, 248],
  '787-2': [80, 100, 89],
  '2345-7': [70, 99, 108],
  '2951-2': [135, 145, 139],
  [POTASSIUM]: [3.5, 5.1, 4.6, 6.5],
  '2075-0': [98, 107, 102],
  '2028-9': [22, 29, 25],
  '17861-6': [8.6, 10.3, 9.4],
  '2160-0': [0.7, 1.3, 1.2],
  '3094-0': [7, 20, 17],
  '98979-8': [60, 120, 78],
  '4548-4': [4, 5.6, 5.9],
  '2093-3': [120, 200, 214],
  '2085-9': [40, 90, 52],
  '13457-7': [50, 130, 128],
  '2571-8': [40, 150, 132],
  '1742-6': [7, 45, 24],
  '1920-8': [8, 40, 22],
  '6768-6': [40, 130, 71],
  '1975-2': [0.1, 1.2, 0.6],
  '1751-7': [3.5, 5, 4.3],
  '2885-2': [6, 8.3, 7.1],
  '3016-3': [0.4, 4, 2.1],
  '3024-7': [0.8, 1.8, 1.2],
  '1988-5': [0, 5, 2.4],
  '2276-4': [15, 200, 64],
  '2132-9': [200, 900, 412],
  '1989-3': [30, 100, 24],
};

const PANELS: Record<string, string[]> = {
  '58410-2': ['6690-2', '789-8', '718-7', '4544-3', '787-2', '777-3'],
  '24321-2': ['2345-7', '2951-2', POTASSIUM, '2075-0', '2028-9', '3094-0', '2160-0', '17861-6'],
  '24323-8': ['2345-7', '2951-2', POTASSIUM, '2075-0', '2028-9', '3094-0', '2160-0', '17861-6', '2885-2', '1751-7', '1975-2', '6768-6', '1742-6', '1920-8'],
  '24331-1': ['2093-3', '2571-8', '2085-9', '13457-7'],
  '24325-3': ['1751-7', '1975-2', '6768-6', '1742-6', '1920-8', '2885-2'],
};

const DANGEROUS_POTASSIUM = 6.8;

/** The laboratory answers what it had time for until now. The first potassium is dangerous, so that the alert is seen. */
export function laboratoryAnswers(world: World, now: string): void {
  for (const order of world.labOrders) {
    const measuredAt = later(order.orderedAt, LABORATORY_TAKES);
    if (order.status !== 'ORDERED' || !isMade(order.id) || measuredAt > now) {
      continue;
    }
    for (const [index, code] of (PANELS[order.code] ?? [order.code]).entries()) {
      const [low, high, usual, dangerousFrom] = MEASURES[code] ?? [];
      const first = code === POTASSIUM && !world.labResults.some((one) => one.code === POTASSIUM && isMade(one.id));
      const value = first ? DANGEROUS_POTASSIUM : (usual ?? 1);
      world.labResults.push({
        id: idAfter(order.id, index),
        labOrderId: order.id,
        code,
        ...coded(code),
        value,
        referenceLow: low ?? null,
        referenceHigh: high ?? null,
        flag: flagOf(value, low, high, dangerousFrom),
        measuredAt,
      });
    }
    changed(order, now, { status: 'RESULTED' });
    const fact = { at: measuredAt, subject: order.id, patientId: order.patientId, actor: null };
    world.facts.push({ ...fact, type: 'lab-result.finalized' });
    if (isDangerous(world, order.id)) {
      world.facts.push({ ...fact, type: 'lab-result.critical' });
    }
  }
}

export const isDangerous = (world: World, orderId: string) =>
  world.labResults.some((one) => one.labOrderId === orderId && one.flag?.startsWith('CRITICAL'));

function flagOf(value: number, low?: number, high?: number, dangerousFrom = Infinity): LabResult['flag'] {
  if (low === undefined || high === undefined) {
    return null;
  }
  if (value >= dangerousFrom) {
    return 'CRITICAL_HIGH';
  }
  if (value > high) {
    return 'HIGH';
  }
  return value < low ? 'LOW' : 'NORMAL';
}
