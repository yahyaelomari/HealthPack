import Link from 'next/link';
import { AppointmentPoster } from '@/components/appointment-slip';
import button from '@/components/button.module.css';
import { Icon } from '@/components/icon';
import { PageHead } from '@/components/page-head';
import { ProblemNote } from '@/components/problem-note';
import { appointment, isOpen } from '@/lib/appointments';
import { titled, words } from '@/lib/words';
import { CancelForm } from './cancel-form';

export const generateMetadata = () => titled('appointment');

export default async function OneAppointment({ params, searchParams }: PageProps<'/appointments/[id]'>) {
  const [{ id }, query, t] = await Promise.all([params, searchParams, words('patient.appointment')]);
  const answer = await appointment(id);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const one = answer.data;
  const happened = (['new', 'moved', 'cancelled'] as const).find((word) => word in query);
  const move = isOpen(one) && (
    <Link className={happened ? button.quiet : button.main} href={`/appointments/${one.id}/move`}>
      {t('move')}
    </Link>
  );
  return (
    <>
      {happened ? (
        <PageHead title={t(happened)} about={t(happened === 'cancelled' ? 'messageOnly' : 'message')} />
      ) : (
        <PageHead title={t('title')} back={{ href: '/appointments', label: t('all') }} />
      )}
      <AppointmentPoster appointment={one}>
        {happened && (
          <>
            <Link className={button.main} href="/appointments">
              {t('all')}
            </Link>
            <Link className={button.quiet} href="/home">
              {t('home')}
            </Link>
          </>
        )}
        {move}
        {!happened && one.status === 'CONFIRMED' && (
          <Link className={button.quiet} href="/documents">
            <Icon name="download" />
            {t('confirmation')}
          </Link>
        )}
        {isOpen(one) && <CancelForm id={one.id} />}
      </AppointmentPoster>
    </>
  );
}
