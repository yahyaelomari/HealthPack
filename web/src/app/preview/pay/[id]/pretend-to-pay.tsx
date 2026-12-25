'use client';

import Link from 'next/link';
import { useActionState } from 'react';
import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import { Row } from '@/components/card';
import { Icon } from '@/components/icon';
import { ProblemNote } from '@/components/problem-note';
import { pretendToPay } from './actions';

export function PretendToPay({
  payment,
  invoice,
  amount,
}: Readonly<{ payment: string; invoice: string; amount: string | null }>) {
  const t = useTranslations('patient.pay');
  const [problem, pay, paying] = useActionState(pretendToPay.bind(null, payment, invoice), null);
  return (
    <form action={pay}>
      {problem && <ProblemNote problem={problem} />}
      <Row>
        <button className={`${button.main} ${button.big}`} type="submit" disabled={paying}>
          <Icon name="card" />
          {amount === null ? t('pretendOnly') : t('pretend', { amount })}
        </button>
        <Link className={button.quiet} href={`/invoices/${encodeURIComponent(invoice)}`}>
          {t('dont')}
        </Link>
      </Row>
    </form>
  );
}
