import type { components, paths } from '@/api/pharmacy';
import { known, openVisit } from './clinical';
import codes from './codes.json';
import { asked, found, only, own, pageOf, reasonIn, Refusal, service } from './routes';
import { changed } from './scheduling';
import { later, refillsLeft } from './seed';
import { newId, type Prescription, type World } from './world';

type Interaction = components['schemas']['InteractionResponse'];

const DAY = 24 * 60 * 60_000;

const { routes, on } = service<paths>();
export { routes as pharmacy };

on('get', '/api/v1/prescriptions', (call) => {
  only(call, 'PATIENT', 'PRACTITIONER', 'PHARMACIST');
  const patientId = asked(call, 'patientId');
  own(call, patientId);
  const statuses = call.query.getAll('status');
  const theirs = call.world.prescriptions.filter(
    (one) => one.patientId === patientId && (statuses.length === 0 || statuses.includes(one.status)),
  );
  return pageOf(call, theirs, 'issuedAt,desc', 'id,desc');
});

on('post', '/api/v1/prescriptions', (call, request) => {
  const { encounterId, code, dosage, quantity, daysSupply, refills } = request;
  const { patientId, practitionerId } = openVisit(call, encounterId);
  const { world, now } = call;
  const drug = { code, display: known(code) };
  if ([quantity, daysSupply].some((number) => !(number >= 1)) || !(refills >= 0) || dosage === '') {
    throw new Refusal(400, 'dosage: must not be blank, with the quantity and the days');
  }
  const taken = takenBy(world, patientId, now);
  const same = taken.find((one) => one.code === code && one.status === 'ACTIVE');
  if (same) {
    throw new Refusal(409, `The patient already has an active prescription for this drug: ${same.id}`);
  }
  const interactions = interactionsOf(drug, taken);
  const dangerous = interactions.filter(({ severity }) => severity === 'CONTRAINDICATED');
  const reason = request.overrideReason?.trim();
  const accepted = dangerous.every(({ otherDrug }) => request.overrideDrugs?.includes(otherDrug.code));
  if (dangerous.length > 0 && !(reason && accepted)) {
    throw new Refusal(
      422,
      'This drug must not be taken together with another one that the patient takes. To prescribe it anyway, give the reason.',
      { interactions },
    );
  }
  const prescription: Prescription = {
    id: newId(world),
    encounterId,
    patientId,
    practitionerId,
    ...drug,
    dosage,
    quantity,
    daysSupply,
    refills,
    refillsLeft: refills,
    timesDispensed: 0,
    status: 'ACTIVE',
    issuedAt: now,
    overrideReason: dangerous.length > 0 ? (reason ?? null) : null,
    cancelReason: null,
    version: 0,
    supplyUntil: null,
  };
  world.prescriptions.push(prescription);
  return { ...prescription, warnings: interactions };
});

on('post', '/api/v1/prescriptions/{id}/dispense', (call, { version, quantity }) => {
  only(call, 'PHARMACIST');
  const { world, now } = call;
  const prescription = activeOne(world, call.part('id'), 'handed out');
  if (prescription.version !== version) {
    throw new Refusal(409, 'Someone else changed this prescription in the same moment. Nothing was saved');
  }
  const { supplyUntil, daysSupply, refills, id } = prescription;
  const timesDispensed = prescription.timesDispensed + 1;
  const status = timesDispensed > refills ? 'COMPLETED' : 'ACTIVE';
  changed(prescription, now, {
    timesDispensed,
    status,
    refillsLeft: refillsLeft({ status, refills, timesDispensed }),
    // Whoever fetches a refill early uses up what is left first
    supplyUntil: later(supplyUntil && supplyUntil > now ? supplyUntil : now, daysSupply * DAY),
  });
  return { id: newId(world), prescriptionId: id, number: timesDispensed, quantity: quantity ?? prescription.quantity, dispensedAt: now };
});

on('post', '/api/v1/prescriptions/{id}/cancel', (call, body) => {
  only(call, 'PRACTITIONER');
  const prescription = activeOne(call.world, call.part('id'), 'cancelled');
  return changed(prescription, call.now, { status: 'CANCELLED', refillsLeft: 0, cancelReason: reasonIn(body) });
});

function activeOne(world: World, id: string, change: string): Prescription {
  const prescription = found(world.prescriptions, id, 'prescription');
  if (prescription.status !== 'ACTIVE') {
    throw new Refusal(409, `Prescription ${id} is ${prescription.status} and can't be ${change}`);
  }
  return prescription;
}

/** What a patient takes: what is prescribed, and what they still have at home from something that is over. */
export function takenBy(world: World, patientId: string, now: string): Prescription[] {
  return world.prescriptions.filter(
    (one) => one.patientId === patientId && (one.status === 'ACTIVE' || (one.supplyUntil !== null && one.supplyUntil > now)),
  );
}

interface Drug {
  code: string;
  display: string;
}

function interactionsOf(drug: Drug, taken: Drug[]): Interaction[] {
  const others = new Map(taken.filter(({ code }) => code !== drug.code).map(({ code, display }) => [code, display]));
  return [...others].flatMap(([code, display]) =>
    ingredientsOf(drug.code).flatMap((ingredient) =>
      ingredientsOf(code).flatMap((other) =>
        codes.interactions
          .filter(([a, b]) => (a === ingredient && b === other) || (a === other && b === ingredient))
          .map(([, , severity, effect = '']) => ({
            severity: severity as Interaction['severity'],
            effect,
            drug: { ...drug, ingredient },
            otherDrug: { code, display, ingredient: other },
          })),
      ),
    ),
  );
}

const ingredientsOf = (code: string) => (codes.ingredients as Record<string, string[]>)[code] ?? [];
