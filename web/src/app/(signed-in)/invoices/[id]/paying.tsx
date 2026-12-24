'use client';

import { useRouter } from 'next/navigation';
import { useActionState, useEffect, useState } from 'react';
import button from '@/components/button.module.css';
import { ProblemNote } from '@/components/problem-note';
import { pay } from '../actions';
import styles from '../invoices.module.css';

export function Pay({ id, amount, begun }: Readonly<{ id: string; amount: string; begun: boolean }>) {
  const [problem, submit, busy] = useActionState(pay.bind(null, id), null);
  return (
    <form className={styles.pay} action={submit}>
      <button className={button.main} type="submit" disabled={busy}>
        {begun ? `Go on paying ${amount}` : `Pay ${amount}`}
      </button>
      <p className={styles.state}>You pay by card on a page of Stripe. HealthPack never sees the card number.</p>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}

const EVERY = 3000;
const TIMES = 20;

/** After paying: Stripe tells the clinic, not the browser, so the page looks again until the news is here. */
export function Confirming() {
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

  return (
    <p className={styles.confirming} role="status">
      {givesUp
        ? 'This takes longer than usual. You don’t have to pay again: please look here once more in a few minutes.'
        : 'Thank you. We are waiting for Stripe to confirm your payment. This only takes a moment.'}
    </p>
  );
}
