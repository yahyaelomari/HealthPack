'use client';

import { useRouter } from 'next/navigation';
import { useActionState, useEffect, useState } from 'react';
import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import { Icon } from '@/components/icon';
import { ProblemNote } from '@/components/problem-note';
import { pay } from '../actions';
import styles from './page.module.css';

export function Pay({ id, amount, begun }: Readonly<{ id: string; amount: string; begun: boolean }>) {
  const t = useTranslations('patient.invoice');
  const [problem, submit, busy] = useActionState(pay.bind(null, id), null);
  return (
    <form className={styles.pay} action={submit}>
      <p className={styles.muted}>{t('stripe')}</p>
      <button className={`${button.main} ${button.big}`} type="submit" disabled={busy}>
        <Icon name="card" />
        {t(begun ? 'goOn' : 'pay', { amount })}
      </button>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}

const EVERY = 3000;
const TIMES = 20;

/** After paying: Stripe tells the clinic, not the browser, so the page looks again until the news is here. */
export function Confirming() {
  const t = useTranslations('patient.invoice');
  const router = useRouter();
  const [givesUp, setGivesUp] = useState(false);

  useEffect(() => {
    let looked = 0;
    const timer = setInterval(() => {
      router.refresh();
      looked += 1;
      if (looked === TIMES) {
        clearInterval(timer);
        setGivesUp(true);
      }
    }, EVERY);
    return () => clearInterval(timer);
  }, [router]);

  return <p role="status">{t(givesUp ? 'longer' : 'waiting')}</p>;
}
