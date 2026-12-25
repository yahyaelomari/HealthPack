import type { components as Audit } from '@/api/audit';
import type { components as Billing } from '@/api/billing';
import type { components as Chat } from '@/api/chat';
import type { components as Clinical } from '@/api/clinical';
import type { components as Identity } from '@/api/identity';
import type { components as Lab } from '@/api/lab';
import type { components as Messages } from '@/api/notification';
import type { components as Patients } from '@/api/patient';
import type { components as Pharmacy } from '@/api/pharmacy';
import type { components as Scheduling } from '@/api/scheduling';

// Copies of what the services answer, so that a changed API breaks the build of the preview too
export type Patient = Patients['schemas']['PatientResponse'];
export type Practitioner = Scheduling['schemas']['PractitionerResponse'];
export type Hours = Scheduling['schemas']['WorkingHours'];
export type Contact = Scheduling['schemas']['PractitionerContactResponse'];
export type Appointment = Scheduling['schemas']['AppointmentResponse'];
export type Encounter = Clinical['schemas']['EncounterResponse'];
export type Observation = Clinical['schemas']['ObservationResponse'];
export type Condition = Clinical['schemas']['ConditionResponse'];
export type LabOrder = Lab['schemas']['LabOrderResponse'];
export type LabResult = Lab['schemas']['LabResultResponse'];
export type Consent = Identity['schemas']['ConsentResponse'];
export type Link = Identity['schemas']['UserLinkResponse'];
export type Preferences = Messages['schemas']['PreferenceResponse'];
export type Payment = Billing['schemas']['PaymentResponse'];
export type Claim = Billing['schemas']['ClaimResponse'];
export type Check = Audit['schemas']['VerificationResponse'];
export type Side = Chat['schemas']['MessageResponse']['sender'];
export type Message = Chat['schemas']['MessageResponse'] & { roomId: string };
export type Room = Pick<Chat['schemas']['RoomResponse'], 'id' | 'type' | 'patientId' | 'practitionerId' | 'status'> & {
  openedAt: string;
};
/** Money is counted in cents, and the sums are made when somebody asks. */
export type Invoice = Omit<Billing['schemas']['InvoiceResponse'], 'lines' | 'total' | 'covered' | 'amountDue'> & {
  lines: { id: string; code: string; quantity: number }[];
  coveredCents: number;
};
/** Something that happened, as Kafka carries it and the audit log keeps it. */
export interface Fact {
  at: string;
  type: string;
  subject: string;
  patientId: string | null;
  /** The login, or null when a service did it by itself. */
  actor: string | null;
}
export type Prescription = Pharmacy['schemas']['PrescriptionResponse'] & {
  /** Until when the patient has some of it. Null before the first time. */
  supplyUntil: string | null;
};

/** Everything that the services know, for one visitor. */
export interface World {
  /** Today, when the visitor came. All invented dates count from it. */
  day: string;
  zone: string;
  patients: Patient[];
  practitioners: Practitioner[];
  /** By the ID of the practitioner, as the contacts are */
  hours: Record<string, Hours[]>;
  contacts: Record<string, Contact>;
  appointments: Appointment[];
  encounters: Encounter[];
  observations: Observation[];
  conditions: Condition[];
  labOrders: LabOrder[];
  labResults: LabResult[];
  prescriptions: Prescription[];
  consents: Consent[];
  links: Link[];
  preferences: Record<string, Preferences>;
  invoices: Invoice[];
  payments: Payment[];
  claims: Claim[];
  rooms: Room[];
  messages: Message[];
  facts: Fact[];
  /** The last time that an administrator had the whole log checked. */
  check: Check | null;
  /** How many things the visitor has made. IDs come from it, so that they are the same each time it is played. */
  made: number;
}

/** Each kind of thing has its own first digits, the same as in infra/demo. */
export const idOf = (kind: string, number: number) => `${kind.repeat(8 / kind.length)}-0000-4000-8000-${String(number).padStart(12, '0')}`;

export const newId = (world: World) => idOf('77', ++world.made);
/** Whether the visitor made it, and not the seed. */
export const isMade = (id: string) => /^7[78]/.test(id);
/** Whether the visitor made it with their own hands, and it didn't come by itself. */
export const isWritten = (id: string) => id.startsWith('77777777-');
/**
 * For what comes by itself after something that the visitor did, such as a lab result. It can't use the counter: whether
 * it is there already depends on when somebody looks.
 */
export const idAfter = (id: string, number: number) => `78${String(number).padStart(6, '0')}${id.slice(8)}`;
