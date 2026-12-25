import { type ClinicTimes, clinicTimes, plusDays } from '@/lib/times';
import codes from './codes.json';
import { seedFacts } from './facts';
import { type Hours, idOf, type Invoice, type LabOrder, type Patient, type Practitioner, type World } from './world';

// The same invented people and the same year as in infra/demo, which fills the real databases. Dates count from today.

const MINUTE = 60_000;
const DAY = 24 * 60 * MINUTE;

const PATIENTS: [first: string, last: string, born: string, gender: Patient['gender'], status?: Patient['status']][] = [
  ['Pat', 'Jones', '1984-05-17', 'OTHER'],
  ['Amina', 'Berrada', '1991-11-02', 'FEMALE'],
  ['Lucas', 'Moreau', '1976-03-28', 'MALE'],
  ['Ingrid', 'Solberg', '1958-08-09', 'FEMALE'],
  ['Mateo', 'Rivas', '2016-01-22', 'MALE'],
  ['Chloe', 'Bennett', '2019-06-14', 'FEMALE'],
  ['Omar', 'Haddad', '1969-12-05', 'MALE'],
  ['Yuki', 'Tanabe', '1998-07-30', 'FEMALE'],
  ['Samuel', 'Okoro', '1987-02-11', 'MALE'],
  ['Elena', 'Petrova', '1949-10-19', 'FEMALE'],
  ['Noah', 'Lindqvist', '2003-04-25', 'MALE', 'INACTIVE'],
  ['Rosa', 'Almeida', '1938-09-03', 'FEMALE', 'DECEASED'],
];

const PRACTITIONERS: [name: string, specialty: Practitioner['specialty']][] = [
  ['Dr. Jamie Doe', 'GENERAL_PRACTICE'],
  ['Dr. Nora Winther', 'CARDIOLOGY'],
  ['Dr. Idris Mansour', 'PEDIATRICS'],
  ['Dr. Clara Voss', 'DERMATOLOGY'],
  ['Dr. Tomas Reyes', 'PSYCHIATRY'],
];

const WORKING_DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'] as const;
const WEEK: Hours[] = WORKING_DAYS.flatMap((day) => [
  { day, from: '09:00', to: '12:00', slotMinutes: 30 },
  { day, from: '14:00', to: '17:00', slotMinutes: 30 },
]);

type Status = World['appointments'][number]['status'];
/** Ahead: 0 is today, 1 the next working day. */
const APPOINTMENTS: [practitioner: number, patient: number, ahead: number, at: string, status: Status, reason: string][] = [
  [1, 2, 0, '09:00', 'COMPLETED', 'Sore throat'],
  [1, 3, 0, '09:30', 'COMPLETED', 'Follow-up'],
  [1, 4, 0, '10:30', 'CONFIRMED', 'Yearly check-up'],
  [1, 7, 0, '14:00', 'CONFIRMED', 'Back pain'],
  [1, 8, 0, '14:30', 'CANCELLED', 'Travel vaccination'],
  [1, 9, 0, '15:30', 'REQUESTED', 'Headaches'],
  [1, 1, 2, '10:00', 'CONFIRMED', 'Blood pressure check'],
  [2, 1, 6, '14:30', 'REQUESTED', 'First cardiology visit'],
  [2, 10, 1, '09:00', 'CONFIRMED', 'Palpitations'],
  [3, 5, 1, '09:30', 'CONFIRMED', 'Growth check'],
  [3, 6, 1, '10:00', 'REQUESTED', 'Vaccination'],
  [4, 8, 3, '16:00', 'CONFIRMED', 'Skin check'],
];

const VISITS: [patient: number, practitioner: number, daysAgo: number, type: World['encounters'][number]['type'], reason: string][] = [
  [1, 1, 350, 'AMBULATORY', 'Tired and short of breath'],
  [1, 1, 320, 'AMBULATORY', 'Blood pressure follow-up'],
  [1, 1, 230, 'AMBULATORY', 'Blood pressure follow-up'],
  [1, 1, 140, 'VIRTUAL', 'Cold'],
  [1, 1, 50, 'AMBULATORY', 'Blood pressure follow-up'],
  [10, 2, 40, 'AMBULATORY', 'Palpitations'],
  [7, 1, 25, 'EMERGENCY', 'Fall at home'],
  [5, 3, 90, 'AMBULATORY', 'Growth check'],
];

const MEASURED: [visit: number, code: string, value: number][] = [
  [1, '8480-6', 158],
  [1, '8462-4', 98],
  [1, '8867-4', 88],
  [1, '29463-7', 91.5],
  [2, '8480-6', 149],
  [2, '8462-4', 94],
  [2, '29463-7', 90.2],
  [3, '8480-6', 138],
  [3, '8462-4', 87],
  [3, '29463-7', 87.4],
  [4, '8310-5', 37.9],
  [5, '8480-6', 128],
  [5, '8462-4', 81],
  [5, '8867-4', 72],
  [5, '29463-7', 84.8],
  [6, '8867-4', 104],
  [7, '8480-6', 134],
  [8, '29463-7', 27.1],
];

const DIAGNOSED: [visit: number, code: string, status: World['conditions'][number]['clinicalStatus']][] = [
  [1, 'I10', 'ACTIVE'],
  [4, 'J06.9', 'RESOLVED'],
  [6, 'R00.2', 'ACTIVE'],
  [7, 'M54.50', 'ACTIVE'],
];

const METABOLIC = '24321-2';
const BLOOD_COUNT = '58410-2';
const POTASSIUM = '2823-3';
const CREATININE = '2160-0';

const ORDERED: [visit: number, daysAgo: number, code: string, priority: LabOrder['priority'], status: LabOrder['status']][] = [
  [1, 350, METABOLIC, 'ROUTINE', 'RESULTED'],
  [2, 320, METABOLIC, 'ROUTINE', 'RESULTED'],
  [3, 230, METABOLIC, 'ROUTINE', 'RESULTED'],
  [5, 50, METABOLIC, 'ROUTINE', 'RESULTED'],
  [5, 2, METABOLIC, 'URGENT', 'RESULTED'],
  // Not today, as in infra/demo: for whoever comes early, that would still be to come
  [5, 1, BLOOD_COUNT, 'ROUTINE', 'ORDERED'],
  [6, 40, BLOOD_COUNT, 'ROUTINE', 'RESULTED'],
];

type Flag = World['labResults'][number]['flag'];
const RESULTS: [order: number, code: string, value: number, low: number, high: number, flag: Flag][] = [
  [1, POTASSIUM, 4.1, 3.5, 5.1, 'NORMAL'],
  [1, CREATININE, 0.9, 0.7, 1.3, 'NORMAL'],
  [2, POTASSIUM, 4.4, 3.5, 5.1, 'NORMAL'],
  [2, CREATININE, 1, 0.7, 1.3, 'NORMAL'],
  [3, POTASSIUM, 4.7, 3.5, 5.1, 'NORMAL'],
  [3, CREATININE, 1.1, 0.7, 1.3, 'NORMAL'],
  [4, POTASSIUM, 5.4, 3.5, 5.1, 'HIGH'],
  [4, CREATININE, 1.4, 0.7, 1.3, 'HIGH'],
  [5, POTASSIUM, 6.6, 3.5, 5.1, 'CRITICAL_HIGH'],
  [5, CREATININE, 1.6, 0.7, 1.3, 'HIGH'],
  [7, '718-7', 11.2, 12, 15.5, 'LOW'],
];

interface Prescribed {
  visit: number;
  daysAgo: number;
  code: string;
  dosage: string;
  quantity: number;
  days: number;
  refills: number;
  handedOut: number;
  /** How many days ago it was handed out for the last time */
  fetched?: number;
  status?: 'COMPLETED' | 'CANCELLED';
  cancelReason?: string;
}

const PRESCRIBED: Prescribed[] = [
  { visit: 1, daysAgo: 350, code: '314076', dosage: '1 tablet each morning', quantity: 90, days: 90, refills: 6, handedOut: 4, fetched: 45 },
  { visit: 5, daysAgo: 2, code: '197361', dosage: '1 tablet each evening', quantity: 30, days: 30, refills: 2, handedOut: 0 },
  {
    visit: 4,
    daysAgo: 140,
    code: '308191',
    dosage: '1 capsule three times a day',
    quantity: 21,
    days: 7,
    refills: 0,
    handedOut: 1,
    fetched: 140,
    status: 'COMPLETED',
  },
  {
    visit: 3,
    daysAgo: 230,
    code: '197805',
    dosage: '1 tablet when it hurts, at most 3 a day',
    quantity: 30,
    days: 10,
    refills: 1,
    handedOut: 1,
    fetched: 230,
    status: 'CANCELLED',
    cancelReason: 'It is hard on the kidneys together with lisinopril',
  },
  {
    visit: 6,
    daysAgo: 40,
    code: '198039',
    dosage: '1 tablet under the tongue when the chest hurts',
    quantity: 25,
    days: 90,
    refills: 3,
    handedOut: 1,
    fetched: 39,
  },
];

const INVOICES: [visit: number, status: Invoice['status'], lines: [code: string, quantity: number][]][] = [
  [1, 'VOID', [['VISIT-AMB', 1], ['LAB-BASIC', 1]]],
  [2, 'ISSUED', [['VISIT-AMB', 1], ['LAB-DRAW', 1], ['LAB-BASIC', 1]]],
  [3, 'ISSUED', [['VISIT-AMB', 1], ['LAB-BASIC', 1]]],
  [4, 'ISSUED', [['VISIT-VIR', 1]]],
  [5, 'DRAFT', [['VISIT-AMB', 1], ['LAB-DRAW', 2], ['LAB-BASIC', 2]]],
  [6, 'DRAFT', [['VISIT-AMB', 1]]],
  [7, 'ISSUED', [['VISIT-EMR', 1], ['IMG-XRAY', 2]]],
];
/** The one of visit 4 was forgotten for a while, and is still in time. */
const FORGOTTEN = 4;

const WRITTEN: [room: number, sender: 'PATIENT' | 'PRACTITIONER', daysAgo: number, at: string, body: string][] = [
  [1, 'PATIENT', 2, '17:05', 'Hello, I started the new tablets yesterday evening. Can I take them with food?'],
  [1, 'PRACTITIONER', 1, '12:28', 'Hello Pat. Yes, with or without food, as you like.\n\nJust take them at the same time every evening.'],
  [1, 'PATIENT', 1, '18:42', 'Thank you! And do I go on with the ones in the morning?'],
  [2, 'PATIENT', 39, '16:00', 'How do I keep the small tablets for my chest?'],
  [2, 'PRACTITIONER', 38, '09:20', 'In the brown bottle they came in, closed and away from heat.'],
];

const patientId = (number: number) => idOf('b', number);
const practitionerId = (number: number) => idOf('c', number);
const encounterId = (number: number) => idOf('e', number);
const labOrderId = (number: number) => idOf('12', number);

/** The text and the usual unit of a code. */
export function coded(code: string): { display: string; unit: string } {
  const [, display = code, unit = ''] =
    [...codes.MEASUREMENT, ...codes.PANEL, ...codes.DRUG, ...codes.DIAGNOSIS].find(([known]) => known === code) ?? [];
  return { display, unit };
}

const clocks = new Map<string, ClinicTimes>();
/** Making one takes longer than everything else here, and each action that is played again needs it. */
export function clockIn(zone: string): ClinicTimes {
  const clock = clocks.get(zone) ?? clinicTimes(zone, 'en-GB');
  clocks.set(zone, clock);
  return clock;
}

/** What everybody finds who comes on this day. */
export function freshWorld(day: string, zone: string): World {
  const times = clockIn(zone);
  const saved = { createdAt: moment(times, plusDays(day, -400), '09:00'), updatedAt: moment(times, plusDays(day, -400), '09:00'), version: 0 };
  const ago = (days: number, at: string) => moment(times, plusDays(day, -days), at);

  const encounters = VISITS.map(([patient, practitioner, daysAgo, type, reason], index) => ({
    ...saved,
    id: encounterId(index + 1),
    patientId: patientId(patient),
    practitionerId: practitionerId(practitioner),
    appointmentId: null,
    type,
    status: 'FINISHED' as const,
    startedAt: ago(daysAgo, '10:00'),
    endedAt: ago(daysAgo, '10:25'),
    reason,
    cancelReason: null,
  }));
  const visit = (number: number) => {
    const found = encounters[number - 1];
    if (!found) {
      throw new Error(`the seed has no visit ${number}`);
    }
    return found;
  };
  const during = (number: number, minutes: number) => later(visit(number).startedAt, minutes * MINUTE);

  const world: World = {
    day,
    zone,
    made: 0,
    patients: PATIENTS.map(([firstName, lastName, birthDate, gender, status = 'ACTIVE'], index) => {
      const number = index + 1;
      return {
        ...saved,
        id: patientId(number),
        mrn: `P-DEMO-${String(number).padStart(3, '0')}`,
        firstName,
        lastName,
        fullName: `${firstName} ${lastName}`,
        birthDate,
        age: ageOn(day, birthDate),
        gender,
        status,
        deceasedDate: status === 'DECEASED' ? '2025-03-12' : null,
        contact: {
          email: `${firstName}.${lastName}@example.com`.toLowerCase(),
          phone: `+1 555 0${100 + number}`,
          address: {
            line1: `${number * 7} Example Street`,
            line2: null,
            city: 'Sampletown',
            postalCode: String(number).padStart(5, '0'),
            countryCode: 'US',
          },
        },
      };
    }),
    practitioners: PRACTITIONERS.map(([fullName, specialty], index) => ({
      ...saved,
      id: practitionerId(index + 1),
      npi: `900000000${index + 1}`,
      fullName,
      specialty,
    })),
    hours: Object.fromEntries(PRACTITIONERS.map((_, index) => [practitionerId(index + 1), WEEK])),
    contacts: Object.fromEntries(
      PRACTITIONERS.map(([name], index) => [
        practitionerId(index + 1),
        { email: `${name.slice(4).replace(' ', '.').toLowerCase()}@clinic.example`, phone: null },
      ]),
    ),
    appointments: APPOINTMENTS.map(([practitioner, patient, ahead, at, status, reason], index) => {
      const slotStart = moment(times, workingDay(day, ahead), at);
      return {
        ...saved,
        id: idOf('d', index + 1),
        practitionerId: practitionerId(practitioner),
        patientId: patientId(patient),
        slotStart,
        slotEnd: later(slotStart, 30 * MINUTE),
        status,
        reason,
        cancelReason: status === 'CANCELLED' ? 'The trip is off' : null,
      };
    }),
    encounters,
    observations: MEASURED.map(([number, code, value], index) => ({
      ...saved,
      id: idOf('9', index + 1),
      encounterId: encounterId(number),
      code,
      ...coded(code),
      value,
      recordedAt: during(number, 5),
    })),
    conditions: DIAGNOSED.map(([number, code, clinicalStatus], index) => ({
      ...saved,
      id: idOf('8', index + 1),
      encounterId: encounterId(number),
      code,
      display: coded(code).display,
      clinicalStatus,
      onsetDate: times.isoDay(visit(number).startedAt),
      recordedAt: during(number, 10),
    })),
    labOrders: ORDERED.map(([number, daysAgo, code, priority, status], index) => ({
      id: labOrderId(index + 1),
      encounterId: encounterId(number),
      patientId: visit(number).patientId,
      practitionerId: visit(number).practitionerId,
      code,
      display: coded(code).display,
      priority,
      status,
      orderedAt: ago(daysAgo, '10:15'),
      cancelReason: null,
      version: 0,
    })),
    labResults: RESULTS.map(([order, code, value, referenceLow, referenceHigh, flag], index) => ({
      id: idOf('13', index + 1),
      labOrderId: labOrderId(order),
      code,
      ...coded(code),
      value,
      referenceLow,
      referenceHigh,
      flag,
      measuredAt: ago(ORDERED[order - 1]?.[1] ?? 0, '14:15'),
    })),
    prescriptions: PRESCRIBED.map(({ visit: number, daysAgo, code, dosage, quantity, days, refills, handedOut, ...one }, index) => {
      const of = visit(number);
      const status = one.status ?? 'ACTIVE';
      return {
        id: idOf('14', index + 1),
        encounterId: of.id,
        patientId: of.patientId,
        practitionerId: of.practitionerId,
        code,
        display: coded(code).display,
        dosage,
        quantity,
        daysSupply: days,
        refills,
        refillsLeft: refillsLeft({ status, refills, timesDispensed: handedOut }),
        timesDispensed: handedOut,
        status,
        issuedAt: ago(daysAgo, '10:20'),
        overrideReason: null,
        cancelReason: one.cancelReason ?? null,
        version: handedOut,
        supplyUntil: one.fetched === undefined ? null : later(ago(one.fetched, '16:00'), days * DAY),
      };
    }),
    consents: [],
    links: [],
    preferences: {},
    invoices: invoicesOf(day, (number) => ({ ...visit(number), daysAgo: VISITS[number - 1]?.[2] ?? 0 })),
    payments: [],
    claims: [],
    rooms: [
      { id: idOf('16', 1), type: 'CARE', patientId: patientId(1), practitionerId: practitionerId(1), status: 'OPEN', openedAt: ago(2, '17:05') },
      { id: idOf('16', 2), type: 'CARE', patientId: patientId(10), practitionerId: practitionerId(2), status: 'CLOSED', openedAt: ago(39, '16:00') },
    ],
    messages: WRITTEN.map(([room, sender, daysAgo, at, body], index) => ({
      id: idOf('17', index + 1),
      roomId: idOf('16', room),
      sender,
      sentAt: ago(daysAgo, at),
      clientId: idOf('18', index + 1),
      read: index !== 2,
      body,
      citations: [],
    })),
    facts: [],
    check: null,
  };
  world.facts = seedFacts(world);
  return world;
}

function invoicesOf(day: string, visit: (number: number) => { id: string; patientId: string; endedAt: string; daysAgo: number }): Invoice[] {
  const days = INVOICES.map(([number, status]) =>
    status === 'DRAFT' ? null : plusDays(day, number === FORGOTTEN ? -5 : 2 - visit(number).daysAgo),
  );
  const numberOf = (issuedOn: string) => {
    const earlier = days.filter((one) => one !== null && one <= issuedOn && one.slice(0, 4) === issuedOn.slice(0, 4));
    return `${issuedOn.slice(0, 4)}-${String(earlier.length).padStart(6, '0')}`;
  };
  return INVOICES.map(([number, status, lines], index) => {
    const { id: encounterId, patientId: patient, endedAt } = visit(number);
    const issuedOn = days[index] ?? null;
    return {
      id: idOf('15', index + 1),
      number: issuedOn && numberOf(issuedOn),
      encounterId,
      patientId: patient,
      status,
      lines: lines.map(([code, quantity], line) => ({ id: idOf('19', index * 10 + line + 1), code, quantity })),
      coveredCents: 0,
      issuedOn,
      dueOn: issuedOn && plusDays(issuedOn, 30),
      voidReason: status === 'VOID' ? 'Charged twice' : null,
      createdAt: later(endedAt, 5 * MINUTE),
    };
  });
}

/** How many refills the patient can still get. The first time isn't one. */
export function refillsLeft(of: { status: string; refills: number; timesDispensed: number }): number {
  if (of.status !== 'ACTIVE') {
    return 0;
  }
  return of.timesDispensed === 0 ? of.refills : of.refills + 1 - of.timesDispensed;
}

/** A time on the clinic's clock, such as 09:30. */
export function moment(times: ClinicTimes, day: string, at: string): string {
  const [hours = 0, minutes = 0] = at.split(':').map(Number);
  return later(times.startOf(day), (hours * 60 + minutes) * MINUTE);
}

export const later = (instant: string, milliseconds: number) => new Date(Date.parse(instant) + milliseconds).toISOString();

export function ageOn(day: string, birthDate: string): number {
  return Number(day.slice(0, 4)) - Number(birthDate.slice(0, 4)) - (day.slice(5) < birthDate.slice(5) ? 1 : 0);
}

/** 0 is the day itself, 1 the next one from Monday to Friday. */
function workingDay(from: string, ahead: number): string {
  let day = from;
  for (let left = ahead; left > 0; ) {
    day = plusDays(day, 1);
    const weekday = new Date(`${day}T00:00:00Z`).getUTCDay();
    left -= weekday === 0 || weekday === 6 ? 0 : 1;
  }
  return day;
}
