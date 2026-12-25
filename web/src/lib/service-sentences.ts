import type en from '@/words/en/problems.json';

export type ProblemKey = Exclude<keyof typeof en, 'fields' | 'field' | 'questionTooLong'>;

const ID = '[\\w-]+';

/** `*` stands for anything, and `#` for an ID, a number or a state. */
const sentence = (text: string) =>
  new RegExp(
    `^${text
      .replace(/[.?()+]/g, '\\$&')
      .replaceAll('*', '.+')
      .replaceAll('#', ID)
      .replaceAll("'", "['’]")
      .replaceAll(' ', ' +')}[.]?$`,
    'i',
  );

/**
 * What the services say when they refuse, in English and with IDs, and which of our own sentences means the same. A new
 * sentence of a service is still shown, as it came. What is here is checked against the services' code by a test.
 */
export const SENTENCES: [string, ProblemKey][] = [
  ['A part of HealthPack does not answer right now. Please try again in a moment', 'noAnswer'],
  ['The * service is not available, try again later', 'noAnswer'],
  ['# is not answering', 'noAnswer'],
  ['The patient could not be looked up, try again later', 'noAnswer'],
  ['The practitioner could not be looked up, try again later', 'noAnswer'],
  ['Something went wrong on our side', 'unexpected'],
  ['This was changed by someone else in the meantime. Please look at it again', 'changedMeanwhile'],
  ['This patient record was changed by someone else — reload and try again', 'changedMeanwhile'],
  ['This appointment was changed by someone else — reload and try again', 'changedMeanwhile'],
  ["The text contains a character that can't be saved", 'badCharacter'],
  ['You can only open your own records', 'ownRecordsOnly'],
  ["Your role doesn't include this: *", 'notInYourRole'],
  ['No patient found with id #', 'patientMissing'],
  ['There is no patient with this ID', 'patientMissing'],
  ['Patient # not found', 'patientMissing'],
  ['Patient # is no longer active', 'patientInactive'],
  ['No practitioner found with id #', 'practitionerMissing'],
  ['Search with # to # characters', 'notAccepted'],
  ['No # found with id #', 'notFound'],
  ['No # found with id: #', 'notFound'],
  ['No push subscription found with id #', 'notFound'],
  ['# # not found', 'notFound'],
  ['Lab order # not found', 'notFound'],
  ['Chat room # not found', 'notFound'],

  ['This slot is no longer available', 'slotTaken'],
  ['Someone else is booking this slot right now', 'slotHeld'],
  ["This is not one of the practitioner's bookable slots", 'slotNotOffered'],
  ['only a requested appointment can be confirmed, was #', 'notToConfirm'],
  ['a # appointment cannot be cancelled', 'notToCancel'],
  ['only a confirmed appointment can be completed, was #', 'notToComplete'],
  ['a # appointment cannot be rescheduled', 'notToMove'],
  ['A practitioner with this NPI is already registered', 'npiTaken'],
  ['Two of these working hours overlap on the same day', 'hoursOverlap'],
  ["'to' must be after 'from'", 'hoursBackwards'],
  ['an appointment cannot be booked in the past', 'slotPast'],
  ['an appointment cannot be rescheduled into the past', 'slotPast'],
  ['must start with the country code, such as +33 6 12 34 56 78', 'phoneCountry'],

  ['A patient with this MRN already exists', 'mrnTaken'],
  ['date of death cannot precede date of birth', 'diedBeforeBirth'],
  ['date of death cannot be in the future', 'diedInFuture'],
  ['birth date cannot be in the future', 'bornInFuture'],
  ['birth date must be in the past', 'bornInFuture'],
  ['must be a valid phone number', 'phoneWrong'],
  ['must be a two-letter ISO 3166-1 country code', 'countryWrong'],
  ['birth date cannot be after the recorded date of death', 'bornAfterDeath'],
  ['a deceased patient cannot be deactivated', 'deadNotClosed'],
  ['only an inactive patient can be reactivated', 'notInactive'],
  ['This login or this record is already linked', 'linkedAlready'],
  ["Your login isn't linked to a patient record. The clinic can do that for you", 'loginNotLinked'],
  ["Your login isn't linked to a patient record yet. The clinic can do that for you", 'loginNotLinked'],
  ["Your login isn't linked to a patient or a practitioner yet. The clinic can do that for you", 'loginNotLinked'],
  ["Your login isn't linked to a practitioner. An administrator can do that", 'practitionerNotLinked'],
  ['Consent # is already withdrawn', 'consentWithdrawn'],

  ['Encounter # is no longer in progress', 'visitClosed'],
  ['Encounter # is closed, nothing can be added to it', 'visitClosed'],
  ['only an in-progress encounter can be finished, was #', 'visitClosed'],
  ['only an in-progress encounter can be cancelled, was #', 'visitClosed'],
  ['Appointment # already has a visit', 'visitExists'],
  ["Lab order # is # and can't be cancelled", 'orderClosed'],
  ['Test # is already ordered in this visit and waits for its result', 'testOrdered'],

  ['The patient already has an active prescription for this drug: #', 'prescribedAlready'],
  ['This drug must not be taken together with another one that the patient takes.*', 'contraindicated'],
  ['Not every drug of this patient could be checked for interactions, try again later', 'notAllChecked'],
  ['Someone else changed this prescription in the same moment. Nothing was saved', 'changedMeanwhile'],
  ['Prescription # has changed since it was opened. Nothing was handed out, look at it again first', 'prescriptionChanged'],
  ['Not more than the prescribed quantity can be handed out', 'tooMuch'],
  ["Prescription # is # and can't be *", 'prescriptionClosed'],
  ['Other prescriptions for this patient are being written, try again', 'othersPrescribe'],

  ['Invoice # has no lines, so there is nothing to pay', 'nothingToPay'],
  ['Invoice # is #, so there is nothing to pay', 'nothingToPay'],
  ["Invoice # is # and can't be made void", 'notVoidable'],
  ['Invoice # is #, only a draft can be changed', 'onlyDrafts'],
  ['The price # is in #, and invoice # in #', 'otherCurrency'],
  ["Paying online isn't possible yet. Please ask the clinic how to pay", 'payingOff'],
  ["Stripe didn't accept this payment. Please ask the clinic how to pay", 'stripeRefused'],
  ["The patient is paying invoice # right now. If they don't finish, a claim is possible in half an hour", 'payingNow'],
  ['The patient is paying invoice # right now. Please try again', 'payingStill'],
  ['Invoice # has a claim already that waits for its answer', 'claimWaits'],
  ['An insurer is looking at invoice #. It can be made void once the claim has its answer', 'insurerLooks'],
  ['Claim # is #, so it has its answer already', 'claimAnswered'],
  ['This payment has just ended. Please try again', 'paymentEnded'],
  ["We are waiting for the insurer's answer about invoice #.*", 'waitForInsurer'],
  ['What is left of invoice # is too small to pay by card.*', 'tooSmall'],

  ['This chat is closed and takes no more messages', 'chatClosed'],
  ['This chat is already closed', 'chatClosed'],
  ['You can write to a practitioner once you have an appointment with them', 'neverMet'],
  ['No live connection can be opened at the moment, try again later', 'noLive'],
  ['You are sending messages very fast. Wait a moment and try again', 'tooFast'],
  ['The assistant is still answering your last question', 'stillAnswering'],
  ["Patient # doesn't allow the assistant", 'assistantNotAllowed'],
  ['Patient # has asked # questions today, and that is the limit', 'assistantLimit'],
  ['Messages in the browser are not set up here', 'pushOff'],

  ['The audit log has not been checked yet', 'neverChecked'],

  ['The preview keeps what you do in your browser, and there is no room left', 'previewFull'],
  ['This part is not in the preview yet', 'previewMissing'],
];

const KNOWN = SENTENCES.map(([text, key]) => ({ pattern: sentence(text), key }));
const QUESTION_TOO_LONG = /^A question to the assistant can have at most (\d+) characters$/;
/** "hours[0].from: must not be null, email: ...", from Bean Validation. The first field is enough to find the mistake. */
const FIELD = /^(?:\w+(?:\[\d+\])?\.)*(\w+): /;

export type Meaning =
  | { key: ProblemKey }
  | { key: 'questionTooLong'; most: number }
  | { key: 'field'; field: string }
  | null;

/** What a service's sentence means, or null when this app doesn't know it. */
export function meaningOf(detail: string): Meaning {
  // What a service says about one field may be a sentence of its own: "contactInfo.phone: must be a valid phone number"
  const said = detail.replace(FIELD, '');
  const known = KNOWN.find(({ pattern }) => pattern.test(said));
  if (known) {
    return { key: known.key };
  }
  const most = QUESTION_TOO_LONG.exec(detail)?.[1];
  if (most) {
    return { key: 'questionTooLong', most: Number(most) };
  }
  const field = FIELD.exec(detail)?.[1];
  return field ? { key: 'field', field } : null;
}
