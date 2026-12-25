import Link from 'next/link';
import button from '@/components/button.module.css';
import { Card, Row } from '@/components/card';
import { PageHead } from '@/components/page-head';
import { ProblemNote } from '@/components/problem-note';
import { WeekPicker } from '@/components/week-picker';
import { appointment, isOpen, practitioner } from '@/lib/appointments';
import { clock } from '@/lib/clock';
import { allWords, titled } from '@/lib/words';
import { move } from '../../actions';

export const generateMetadata = () => titled('move');

export default async function Move({ params, searchParams }: PageProps<'/appointments/[id]/move'>) {
  const [{ id }, { from }, t, times] = await Promise.all([params, searchParams, allWords(), clock()]);
  const answer = await appointment(id);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const one = answer.data;
  if (!isOpen(one)) {
    return (
      <>
        <PageHead
          title={t('patient.move.title')}
          back={{ href: '/appointments', label: t('patient.appointment.all') }}
        />
        <Card>
          <Row between>
            <p>{t('patient.move.tooLate')}</p>
            <Link className={button.main} href="/book">
              {t('patient.move.new')}
            </Link>
          </Row>
        </Card>
      </>
    );
  }
  const who = await practitioner(one.practitionerId);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  return (
    <>
      <PageHead
        title={t('patient.move.title')}
        about={t.rich('patient.move.about', {
          when: t('common.at', { day: times.day(one.slotStart), time: times.time(one.slotStart) }),
          name: who.data.fullName,
          bdi: (name) => <bdi>{name}</bdi>,
        })}
        back={{ href: `/appointments/${id}`, label: t('patient.move.keep') }}
      />
      <WeekPicker
        practitioner={who.data}
        from={from}
        hrefFor={(day) => `/appointments/${id}/move?from=${day}`}
        finish={move.bind(null, id, one.version)}
        finishLabel={t('patient.move.here')}
        asksForReason={false}
      />
    </>
  );
}
