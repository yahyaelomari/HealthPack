import type { Happening } from '@/lib/record';
import { unitInWords } from '@/lib/units';
import { CONDITION_STATUS, VISIT_TYPES } from '@/lib/visit-words';

const REPORT: Record<string, string> = {
  NORMAL: 'Everything is normal',
  ABNORMAL: 'Something is outside the normal range',
  CRITICAL: 'A value is dangerous',
};

/** The schema sends types and statuses as text, so that a new one doesn't break an old page. Then it is shown as it is. */
const known = (words: Record<string, string>, value: string | null) => (value ? (words[value] ?? value) : null);

/** What an entry of the timeline says, in a line or two. */
export function inWords(one: Happening): { title: string; detail: string | null } {
  const text = one.text ?? 'No description';
  switch (one.kind) {
    case 'VISIT': {
      const details = [
        one.text,
        one.practitioner && `with ${one.practitioner.fullName}`,
        one.status === 'IN_PROGRESS' && 'going on now',
      ].filter(Boolean);
      return {
        title: `Visit: ${(known(VISIT_TYPES, one.visitType) ?? 'at the clinic').toLowerCase()}`,
        detail: details.join(', ') || null,
      };
    }
    case 'OBSERVATION':
      return { title: text, detail: one.value && `${one.value} ${unitInWords(one.unit ?? '')}`.trim() };
    case 'CONDITION':
      return { title: `Diagnosis: ${text}`, detail: known(CONDITION_STATUS, one.status) };
    case 'LAB_REPORT':
      return { title: `Lab report: ${text}`, detail: known(REPORT, one.status) };
  }
}
