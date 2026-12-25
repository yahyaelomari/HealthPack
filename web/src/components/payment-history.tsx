import { amounts, clock } from '@/lib/clock';
import type { Payment } from '@/lib/payments';
import type { ClinicTimes } from '@/lib/times';
import { type Said, words } from '@/lib/words';
import { Card } from './card';
import type { IconName } from './icon';
import { Item, Items } from './items';
import { Star, type Tone } from './star';

const LOOK: Record<Exclude<Payment['status'], 'EXPIRED'>, { icon: IconName; tone: Tone }> = {
  STARTED: { icon: 'clock', tone: 'saffron' },
  WAITING: { icon: 'clock', tone: 'saffron' },
  PAID: { icon: 'check', tone: 'emerald' },
  REFUNDING: { icon: 'back', tone: 'cobalt' },
  REFUNDED: { icon: 'back', tone: 'cobalt' },
  FAILED: { icon: 'attention', tone: 'red' },
};

/** What became of each attempt to pay. One that was never finished is only worth a line while it is open. */
export async function PaymentHistory({
  payments,
  forStaff = false,
}: Readonly<{ payments: Payment[]; forStaff?: boolean }>) {
  const shown = payments.flatMap(({ status, ...one }) => (status === 'EXPIRED' ? [] : [{ ...one, status }]));
  if (shown.length === 0) {
    return null;
  }
  const [t, times, inWords] = await Promise.all([words('payments'), clock(), amounts()]);
  return (
    <Card title={t('title')}>
      <Items>
        {shown.map((payment) => (
          <Item
            key={payment.id}
            lead={<Star {...LOOK[payment.status]} />}
            title={<bdi>{inWords(payment.amount)}</bdi>}
            about={
              <>
                {stateInWords(payment, times, forStaff, t)}
                {forStaff && payment.sessionId && (
                  <>
                    {'. '}
                    {t('inStripe')} <code dir="ltr">{payment.sessionId}</code>
                  </>
                )}
              </>
            }
          />
        ))}
      </Items>
    </Card>
  );
}

function stateInWords(
  { status, startedAt, paidAt }: Omit<Payment, 'status'> & { status: keyof typeof LOOK },
  times: Pick<ClinicTimes, 'day'>,
  forStaff: boolean,
  t: Said<'payments'>,
): string {
  const started = { date: times.day(startedAt) };
  switch (status) {
    case 'STARTED':
    case 'WAITING':
      return t('open', started);
    case 'PAID':
      return t('paid', { date: times.day(paidAt ?? startedAt) });
    case 'REFUNDING':
      return t('refunding');
    case 'REFUNDED':
      return t('refunded');
    case 'FAILED':
      return t(forStaff ? 'failedForStaff' : 'failed', started);
  }
}
