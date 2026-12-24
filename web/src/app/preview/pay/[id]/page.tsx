import type { Metadata } from 'next';
import { notFound } from 'next/navigation';
import { Notice } from '@/components/notice';
import { settings } from '@/lib/settings';
import { PretendToPay } from './pretend-to-pay';

export const metadata: Metadata = { title: 'Pretend payment' };

/** Stands in for the page of Stripe. It asks for no card, so that nobody types a real one. */
export default async function PretendPayment({ params, searchParams }: PageProps<'/preview/pay/[id]'>) {
  if (!settings().preview) {
    notFound();
  }
  const [{ id }, { invoice }] = await Promise.all([params, searchParams]);
  return (
    <Notice title="Pretend payment">
      <p>In the real system you would enter your card on Stripe’s page now. Here no money moves, and no card is needed.</p>
      <PretendToPay payment={id} invoice={typeof invoice === 'string' ? invoice : ''} />
    </Notice>
  );
}
