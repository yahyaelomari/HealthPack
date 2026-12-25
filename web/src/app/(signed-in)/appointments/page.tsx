import Link from 'next/link';
import { AppointmentSlip } from '@/components/appointment-slip';
import button from '@/components/button.module.css';
import { Card } from '@/components/card';
import { Icon, type IconName } from '@/components/icon';
import { Item, Items } from '@/components/items';
import { NotLinked } from '@/components/not-linked';
import { PageHead } from '@/components/page-head';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import { Star, type Tone } from '@/components/star';
import { appointmentsOf, isOpen, type Listed } from '@/lib/appointments';
import { clock } from '@/lib/clock';
import { me } from '@/lib/me';
import { pageNumber } from '@/lib/pages';
import { named } from '@/lib/terms';
import { capital } from '@/lib/times';
import { allWords, titled } from '@/lib/words';

export const generateMetadata = () => titled('appointments');

export default async function Appointments({ searchParams }: PageProps<'/appointments'>) {
  const [who, { page }] = await Promise.all([me(), searchParams]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  if (!who.data.patientId) {
    return <NotLinked roles={who.data.roles} />;
  }
  const [answer, t] = await Promise.all([appointmentsOf(who.data.patientId, pageNumber(page)), allWords()]);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { appointments, page: shown, totalPages } = answer.data;
  // The service gives the latest first. Of those still to come, the next one matters most
  const open = appointments.filter((one) => isOpen(one)).reverse();
  const past = appointments.filter((one) => !isOpen(one));
  return (
    <>
      <PageHead title={t('titles.appointments')}>
        <Link className={button.main} href="/book">
          <Icon name="plus" />
          {t('titles.book')}
        </Link>
      </PageHead>
      {appointments.length === 0 && (
        <Card>
          <p>
            {t('patient.appointments.none')} <Link href="/book">{t('patient.appointments.first')}</Link>
          </p>
        </Card>
      )}
      {open.map((one) => (
        <AppointmentSlip key={one.id} appointment={one}>
          <Link className={button.main} href={`/appointments/${one.id}`}>
            {t('patient.appointments.look')}
          </Link>
          <Link className={button.quiet} href={`/appointments/${one.id}/move`}>
            {t('patient.appointments.move')}
          </Link>
        </AppointmentSlip>
      ))}
      {past.length > 0 && (
        <Card title={t('patient.appointments.past')} tight>
          <Items>
            {past.map((one) => (
              <Past key={one.id} appointment={one} />
            ))}
          </Items>
        </Card>
      )}
      <Pager page={shown} totalPages={totalPages} hrefFor={(number) => `/appointments?page=${number}`} />
    </>
  );
}

const LOOK: Record<Listed['status'], { icon: IconName; tone: Tone; edge?: Tone }> = {
  REQUESTED: { icon: 'clock', tone: 'pale' },
  CONFIRMED: { icon: 'clock', tone: 'pale' },
  COMPLETED: { icon: 'check', tone: 'pale' },
  CANCELLED: { icon: 'cross', tone: 'white', edge: 'pale' },
};

async function Past({
  appointment: { slotStart, practitionerName, reason, status, cancelReason },
}: Readonly<{ appointment: Listed }>) {
  const [t, times] = await Promise.all([allWords(), clock()]);
  return (
    <Item
      lead={<Star {...LOOK[status]} size={46} />}
      title={capital(t('common.at', { day: times.day(slotStart), time: times.time(slotStart) }))}
      about={
        <>
          <bdi>{practitionerName ?? t('common.nameMissing')}</bdi>
          {reason && (
            <>
              {'. '}
              <bdi>{reason}</bdi>
            </>
          )}
        </>
      }
    >
      <span>
        {t(`appointmentStatus.${status}`)}
        {cancelReason && (
          <>
            <br />
            <bdi>{named(cancelReason, (term) => t(`terms.${term}`))}</bdi>
          </>
        )}
      </span>
    </Item>
  );
}
