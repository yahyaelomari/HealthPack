'use client';

import { useActionState } from 'react';
import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import { Card } from '@/components/card';
import { ProblemNote } from '@/components/problem-note';
import { Star } from '@/components/star';
import { checkNow } from './actions';
import styles from './audit.module.css';

export interface Check {
  /** "Wednesday 23 December at 2:00" */
  when: string;
  /** How many entries are right, counted from the first. */
  entries: number;
  brokenAt: number | null;
  problem: string | null;
}

/** What the service writes about the first entry that is wrong, and our words for it. */
const WRONG: Record<string, 'missing' | 'changed' | 'replaced' | 'cut' | 'end'> = {
  missing: 'missing',
  changed: 'changed',
  'another one than at an earlier check': 'replaced',
  'missing, but it was here at an earlier check': 'cut',
  'missing, or the noted end of the log was changed': 'end',
};

/** Whether somebody changed the log behind the application's back. */
export function ChainState({ check }: Readonly<{ check: Check | null }>) {
  const t = useTranslations('office.audit.chain');
  const [problem, start, busy] = useActionState(checkNow, null);
  const broken = check?.brokenAt != null;
  return (
    <section aria-label={t('label')} data-broken={broken}>
      <Card shade={broken ? 'red' : check ? 'emerald' : 'saffron'}>
        <div className={styles.check}>
          <Star
            icon={broken ? 'alert' : check ? 'shield' : 'question'}
            tone={broken ? 'red' : check ? 'emerald' : 'saffron'}
            size={72}
          />
          <div className={styles.finding} aria-live="polite">
            <Finding check={check} />
          </div>
          <form action={start}>
            <button className={button.main} type="submit" disabled={busy}>
              {busy ? t('checking') : t(check ? 'again' : 'check')}
            </button>
          </form>
        </div>
        {problem && <ProblemNote problem={problem} />}
      </Card>
    </section>
  );
}

function Finding({ check }: Readonly<{ check: Check | null }>) {
  const t = useTranslations('office.audit.chain');
  if (!check) {
    return (
      <>
        <h2>{t('unchecked')}</h2>
        <p>{t('uncheckedText')}</p>
      </>
    );
  }
  const { when, entries, brokenAt, problem } = check;
  if (brokenAt === null) {
    return (
      <>
        <h2>{t('whole')}</h2>
        <p>
          {t('checked', { count: entries, when })} <span>{t('nothing')}</span>
        </p>
      </>
    );
  }
  const wrong = WRONG[problem ?? ''];
  return (
    <>
      <h2>{wrong ? t(wrong, { position: brokenAt }) : t('wrong', { position: brokenAt, problem: problem ?? '' })}</h2>
      <p>
        {entries > 0 && <span>{t('trusted', { count: entries })} </span>}
        {t('found', { when })}
      </p>
    </>
  );
}
