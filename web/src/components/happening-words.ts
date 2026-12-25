import type { Happening } from '@/lib/record';
import { named } from '@/lib/terms';
import { unitInWords } from '@/lib/units';
import type { Speak } from '@/words/speak';
import type { IconName } from './icon';
import type { Tone } from './star';

/** The schema sends types and statuses as text, so that a new one doesn't break an old page. Then it is shown as it is. */
function known(area: 'visitType' | 'conditionStatus' | 'happened.report', value: string | null, t: Speak): string | null {
  const key = `${area}.${value}` as 'visitType.VIRTUAL';
  return value !== null && t.has(key) ? t(key) : value;
}

/** What an entry of the timeline says, in a line or two. `say` writes a number. */
export function inWords(
  one: Happening,
  t: Speak,
  say: (value: string) => string,
): { title: string; detail: string | null } {
  const name = one.text ? named(one.text, (term) => t(`terms.${term}`)) : t('happened.noText');
  switch (one.kind) {
    case 'VISIT': {
      const details = [
        one.text,
        one.practitioner && t('happened.with', { name: one.practitioner.fullName }),
        one.status === 'IN_PROGRESS' && t('happened.now'),
      ].filter(Boolean);
      return {
        title: t('happened.visit', { type: (known('visitType', one.visitType, t) ?? '–').toLocaleLowerCase() }),
        detail: details.join(t('common.comma')) || null,
      };
    }
    case 'OBSERVATION':
      return { title: name, detail: one.value && `${say(one.value)} ${unitInWords(one.unit ?? '')}`.trim() };
    case 'CONDITION':
      return { title: t('happened.condition', { name }), detail: known('conditionStatus', one.status, t) };
    case 'LAB_REPORT':
      return { title: t('happened.labReport', { name }), detail: known('happened.report', one.status, t) };
  }
}

/** Pale when nobody can say. That isn't the same as normal. */
const REPORT: Record<string, Tone> = { NORMAL: 'emerald', ABNORMAL: 'saffron', CRITICAL: 'red' };

/** The tile next to an entry of the timeline. */
export function lookOf({ kind, status, visitType }: Happening): { icon: IconName; tone: Tone } {
  switch (kind) {
    case 'VISIT':
      return { icon: visitType === 'VIRTUAL' ? 'video' : 'stethoscope', tone: 'emerald' };
    case 'OBSERVATION':
      return { icon: 'heart', tone: 'cobalt' };
    case 'CONDITION':
      return { icon: 'book', tone: status === 'RESOLVED' ? 'pale' : 'cobalt' };
    case 'LAB_REPORT':
      return { icon: 'flask', tone: REPORT[status ?? ''] ?? 'pale' };
  }
}
