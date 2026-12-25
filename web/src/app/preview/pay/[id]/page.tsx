import { notFound } from 'next/navigation';
import { Notice } from '@/components/notice';
import { amounts } from '@/lib/clock';
import { invoice } from '@/lib/invoices';
import { settings } from '@/lib/settings';
import { allWords, titled } from '@/lib/words';
import { PretendToPay } from './pretend-to-pay';

export const generateMetadata = () => titled('pay');

/** Stands in for the page of Stripe. It asks for no card, so that nobody types a real one. */
export default async function PretendPayment({ params, searchParams }: PageProps<'/preview/pay/[id]'>) {
  if (!settings().preview) {
    notFound();
  }
  const [{ id }, query, t, inWords] = await Promise.all([params, searchParams, allWords(), amounts()]);
  const invoiceId = typeof query.invoice === 'string' ? query.invoice : '';
  const answer = invoiceId === '' ? null : await invoice(invoiceId);
  return (
    <div data-role="patient">
      <Notice title={t('titles.pay')} picture="patient">
        <p>{t('patient.pay.text')}</p>
        <PretendToPay payment={id} invoice={invoiceId} amount={answer?.ok ? inWords(answer.data.amountDue) : null} />
      </Notice>
    </div>
  );
}
