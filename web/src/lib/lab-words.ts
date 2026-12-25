import type { components } from '@/api/lab';
import type { IconName } from '@/components/icon';
import type { Tone } from '@/components/star';
import type { Speak } from '@/words/speak';

type Value = components['schemas']['LabResultResponse'];

/** GraphQL sends decimal numbers as text. */
interface Range {
  referenceLow: number | string | null;
  referenceHigh: number | string | null;
}

/** Nothing when nobody can say. That isn't the same as normal. */
export const flagInWords = (flag: Value['flag'], t: Speak): string => t(flag ? `flag.${flag}` : 'flag.none');

export const isCritical = (flag: Value['flag']): boolean => flag === 'CRITICAL_LOW' || flag === 'CRITICAL_HIGH';

export const isOutside = (flag: Value['flag']): boolean => flag !== null && flag !== 'NORMAL';

/** "3.5 to 5.1", "up to 5.2", "from 60", or nothing. `say` writes the numbers. */
export function normalRange(
  { referenceLow: low, referenceHigh: high }: Range,
  t: Speak,
  say: (value: number | string) => string,
): string | null {
  if (low !== null && high !== null) {
    return t('range.between', { low: say(low), high: say(high) });
  }
  if (high !== null) {
    return t('range.upTo', { high: say(high) });
  }
  return low === null ? null : t('range.from', { low: say(low) });
}

/** The colour and the drawing of a value: how far it is from normal can be seen before it is read. */
export function lookOfFlag(flag: Value['flag']): { icon: IconName; tone: Tone } {
  if (flag === null) {
    return { icon: 'question', tone: 'pale' };
  }
  if (isCritical(flag)) {
    return { icon: 'attention', tone: 'red' };
  }
  return flag === 'NORMAL' ? { icon: 'check', tone: 'emerald' } : { icon: 'attention', tone: 'saffron' };
}
