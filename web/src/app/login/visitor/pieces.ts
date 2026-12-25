import type { IconName } from '@/components/icon';
import type { Tone } from '@/components/star';
import type { Words } from '@/words/words';

/** The fifteen services, by their names among the words of the start page. */
export const PIECES: readonly { is: keyof Words['start']['piece']; icon: IconName; tone: Tone }[] = [
  { is: 'gateway', icon: 'door', tone: 'emerald' },
  { is: 'identity', icon: 'key', tone: 'cobalt' },
  { is: 'patient', icon: 'people', tone: 'saffron' },
  { is: 'scheduling', icon: 'calendar', tone: 'emerald' },
  { is: 'clinical', icon: 'stethoscope', tone: 'cobalt' },
  { is: 'lab', icon: 'flask', tone: 'red' },
  { is: 'pharmacy', icon: 'pill', tone: 'emerald' },
  { is: 'billing', icon: 'card', tone: 'saffron' },
  { is: 'terminology', icon: 'book', tone: 'cobalt' },
  { is: 'bff', icon: 'forward', tone: 'emerald' },
  { is: 'document', icon: 'document', tone: 'saffron' },
  { is: 'notification', icon: 'bell', tone: 'red' },
  { is: 'audit', icon: 'shield', tone: 'cobalt' },
  { is: 'chat', icon: 'chat', tone: 'emerald' },
  { is: 'ai', icon: 'assistant', tone: 'saffron' },
];
