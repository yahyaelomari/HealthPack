import type { IconName } from '@/components/icon';
import type { Tone } from '@/components/star';

interface Look {
  icon: IconName;
  tone: Tone;
}

/** By what the fact is about: the part of its name before the dot. */
const ABOUT: Record<string, Look> = {
  patient: { icon: 'people', tone: 'emerald' },
  consent: { icon: 'lock', tone: 'cobalt' },
  practitioner: { icon: 'stethoscope', tone: 'ink' },
  appointment: { icon: 'calendar', tone: 'cobalt' },
  encounter: { icon: 'stethoscope', tone: 'emerald' },
  observation: { icon: 'heart', tone: 'cobalt' },
  condition: { icon: 'book', tone: 'cobalt' },
  'lab-order': { icon: 'flask', tone: 'cobalt' },
  'lab-result': { icon: 'flask', tone: 'emerald' },
  prescription: { icon: 'pill', tone: 'saffron' },
  invoice: { icon: 'card', tone: 'cobalt' },
  claim: { icon: 'shield', tone: 'cobalt' },
  document: { icon: 'document', tone: 'saffron' },
  'chat-room': { icon: 'chat', tone: 'emerald' },
  'chat-message': { icon: 'chat', tone: 'emerald' },
};

const DONE = new Set(['completed', 'finished', 'paid', 'dispensed', 'resolved']);
const UNDONE = new Set(['cancelled', 'voided', 'withdrawn', 'deactivated']);

/** The tile of a fact in the log. One that is newer than this page has a plain one. */
export function lookOf(type: string): Look {
  const [about = '', what = ''] = type.split('.');
  if (type === 'lab-result.critical') {
    return { icon: 'alert', tone: 'red' };
  }
  if (DONE.has(what)) {
    return { icon: 'check', tone: 'emerald' };
  }
  if (UNDONE.has(what)) {
    return { icon: 'cross', tone: 'ink' };
  }
  return ABOUT[about] ?? { icon: 'question', tone: 'pale' };
}
