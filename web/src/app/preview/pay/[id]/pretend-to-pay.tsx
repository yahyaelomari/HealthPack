'use client';

import Link from 'next/link';
import { useActionState } from 'react';
import button from '@/components/button.module.css';
import { ProblemNote } from '@/components/problem-note';
import { pretendToPay } from './actions';

export function PretendToPay({ payment, invoice }: Readonly<{ payment: string; invoice: string }>) {
  const [problem, pay, paying] = useActionState(pretendToPay.bind(null, payment, invoice), null);
  return (
    <form action={pay}>
      {problem && <ProblemNote problem={problem} />}
      <p>
        <button className={button.main} type="submit" disabled={paying}>
          Pretend to pay
        </button>{' '}
        <Link className={button.quiet} href={`/invoices/${encodeURIComponent(invoice)}`}>
          Go back
        </Link>
      </p>
    </form>
  );
}
