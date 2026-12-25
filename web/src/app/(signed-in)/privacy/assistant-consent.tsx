'use client';

import { useActionState } from 'react';
import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import { ProblemNote } from '@/components/problem-note';
import { STAR, Star } from '@/components/star';
import { decideAboutAssistant } from './actions';
import styles from './privacy.module.css';

const POINTS = ['reads', 'sent', 'kept', 'change'] as const;

/** Says what is true now, and offers the other choice. `since` is null when the patient never decided. */
export function AssistantConsent({ granted, since }: Readonly<{ granted: boolean; since: string | null }>) {
  const t = useTranslations('patient.privacy');
  const [problem, decide, busy] = useActionState(decideAboutAssistant, null);
  return (
    <section className={styles.card} aria-labelledby="assistant">
      <Star icon="assistant" tone="white" edge="cobalt" size={120} />
      <div className={styles.words}>
        <h2 id="assistant">{t('assistant')}</h2>
        <p role="status" className={styles.state}>
          {granted && t('allowedSince', { moment: since ?? '' })}
          {!granted && (since ? t('notAllowedSince', { moment: since }) : t('never'))}
        </p>
        <p className={styles.text}>{t('text')}</p>
        <h3>{t('ifAllowed')}</h3>
        <ul className={styles.points}>
          {POINTS.map((point) => (
            <li key={point}>
              <svg viewBox="0 0 100 100" aria-hidden="true">
                <path d={STAR} />
              </svg>
              <span>{t(`points.${point}`)}</span>
            </li>
          ))}
        </ul>
        <form action={decide}>
          <button
            className={`${granted ? button.danger : button.main} ${button.big}`}
            type="submit"
            name="decision"
            value={granted ? 'withdraw' : 'allow'}
            disabled={busy}
          >
            {t(granted ? 'stop' : 'allow')}
          </button>
        </form>
        {problem && <ProblemNote problem={problem} />}
      </div>
    </section>
  );
}
