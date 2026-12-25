'use client';

import { useActionState } from 'react';
import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import styles from '@/components/closed-form.module.css';
import { ProblemNote } from '@/components/problem-note';
import { StarCard } from '../../star-card';
import { setActive } from '../actions';

/** For a patient who moved away, for example. Nothing is ever deleted, so it can be taken back. */
export function CloseRecord({ id, active }: Readonly<{ id: string; active: boolean }>) {
  const t = useTranslations(active ? 'office.close' : 'office.reopen');
  const [problem, submit, busy] = useActionState(setActive.bind(null, id, !active), null);
  return (
    <StarCard icon="door" tone="pale" title={t('title')}>
      <p>{t('about')}</p>
      {/* The key closes it again afterwards. Otherwise the second click of two would land on the opposite button */}
      <details
        key={String(active)}
        className={active ? styles.closed : `${styles.closed} ${styles.harmless}`}
        open={problem ? true : undefined}
      >
        <summary>{t('start')}</summary>
        <form action={submit}>
          {problem && <ProblemNote problem={problem} />}
          <button className={active ? button.danger : button.quiet} type="submit" disabled={busy}>
            {t('sure')}
          </button>
        </form>
      </details>
    </StarCard>
  );
}
