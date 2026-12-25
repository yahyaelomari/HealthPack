import type { useTranslations } from 'use-intl';
import type { Problem } from './answer';
import { type Meaning, meaningOf, type ProblemKey } from './service-sentences';

type Say = ReturnType<typeof useTranslations<'problems'>>;

const GENERAL: Record<number, ProblemKey> = {
  400: 'notAccepted',
  401: 'loginEnded',
  403: 'notOpen',
  404: 'notThere',
  409: 'notPossible',
  422: 'notAccepted',
  429: 'tooMany',
  502: 'noAnswer',
  503: 'noAnswer',
  504: 'noAnswer',
};

export interface Refused {
  status: number;
  /** The service's own sentence, in English. */
  said: string | null;
  correlationId?: string | null;
}

/**
 * A refusal in the reader's language. A sentence that this app doesn't know is shown as it is to those who read English,
 * and to the others below a general one.
 */
export function refusal({ status, said, correlationId = null }: Refused, t: Say, readsEnglish: boolean): Problem {
  const general = t(GENERAL[status] ?? 'unexpected');
  if (said === null) {
    return { status, detail: general, correlationId };
  }
  const meaning = meaningOf(said);
  const known = inWords(meaning, t);
  if (known !== null) {
    // Our sentence only says which field it is. What is wrong with it is in the service's own
    const original = meaning?.key === 'field' ? { original: said } : {};
    return { status, detail: known, ...original, correlationId };
  }
  return readsEnglish
    ? { status, detail: said, correlationId }
    : { status, detail: general, original: said, correlationId };
}

function inWords(meaning: Meaning, t: Say): string | null {
  if (meaning === null) {
    return null;
  }
  switch (meaning.key) {
    case 'questionTooLong':
      return t('questionTooLong', { most: meaning.most });
    case 'field': {
      const field = `fields.${meaning.field}` as 'fields.phone';
      return t.has(field) ? t('field', { field: t(field) }) : null;
    }
    default:
      return t(meaning.key);
  }
}
