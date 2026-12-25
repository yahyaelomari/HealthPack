import Link from 'next/link';
import type { ReactNode } from 'react';
import { AppointmentPoster } from '@/components/appointment-slip';
import button from '@/components/button.module.css';
import { Card, Row } from '@/components/card';
import { Icon, type IconName } from '@/components/icon';
import { PageHead } from '@/components/page-head';
import { ProblemNote } from '@/components/problem-note';
import { Star, type Tone } from '@/components/star';
import { nextAppointment } from '@/lib/appointments';
import { clock } from '@/lib/clock';
import { capital } from '@/lib/times';
import { allWords } from '@/lib/words';
import { AssistantTile } from './home/assistant-tile';
import { glanceAt } from './home/glance';
import styles from './patient-home.module.css';

/** The start of a patient: what is urgent, the next appointment, and the way to everything else. */
export async function PatientHome({ patientId }: Readonly<{ patientId: string }>) {
  const [next, { firstName, toPickUp, dangerous }, t, times] = await Promise.all([
    nextAppointment(patientId),
    glanceAt(patientId),
    allWords(),
    clock(),
  ]);
  return (
    <>
      {dangerous && (
        <div className={styles.danger} role="alert">
          <Icon name="alert" size={30} />
          <p>
            <strong>
              {t('patient.home.danger.title', { date: times.dateOnly(times.isoDay(dangerous.measuredAt)) })}
            </strong> {t('patient.home.danger.text')}
          </p>
          <Link className={button.quiet} href={`/results/${dangerous.report}`}>
            {t('patient.home.danger.look')}
          </Link>
        </div>
      )}
      <PageHead
        title={
          firstName
            ? t.rich('patient.home.hello', { name: firstName, bdi: (name) => <bdi>{name}</bdi> })
            : t('patient.home.welcome')
        }
        about={capital(times.day(new Date().toISOString()))}
      />
      {!next.ok && <ProblemNote problem={next.problem} />}
      {next.ok && next.data && (
        <AppointmentPoster appointment={next.data} lead={t('patient.home.next')}>
          <Link className={button.main} href={`/appointments/${next.data.id}`}>
            {t('patient.home.look')}
          </Link>
          <Link className={button.quiet} href={`/appointments/${next.data.id}/move`}>
            {t('patient.home.move')}
          </Link>
          <Link className={button.quiet} href="/book">
            <Icon name="plus" />
            {t('patient.home.another')}
          </Link>
        </AppointmentPoster>
      )}
      {next.ok && !next.data && (
        <Card>
          <Row between>
            <h2>{t('patient.home.none')}</h2>
            <Link className={button.main} href="/book">
              <Icon name="plus" />
              {t('titles.book')}
            </Link>
          </Row>
        </Card>
      )}
      <nav aria-label={t('patient.home.everything')}>
        <ul className={styles.tiles}>
          <Tile
            href="/book"
            icon="calendar"
            tone="emerald"
            name={t('patient.home.book')}
            about={t('patient.home.about.book')}
          />
          <Tile
            href="/results"
            icon="flask"
            tone="red"
            name={t('tabs.results')}
            about={t('patient.home.about.results')}
          />
          <Tile
            href="/prescriptions"
            icon="pill"
            tone="saffron"
            name={t('tabs.prescriptions')}
            about={t('patient.home.about.prescriptions', { count: toPickUp })}
          />
          <Tile
            href="/documents"
            icon="document"
            tone="cobalt"
            name={t('tabs.documents')}
            about={t('patient.home.about.documents')}
          />
          <Tile href="/chat" icon="chat" tone="emerald" name={t('menu.chat')} about={t('patient.home.about.chat')} />
          <Tile
            icon="assistant"
            tone="saffron"
            name={t('chat.names.assistant')}
            about={t('patient.home.about.assistant')}
          />
          <Tile
            href="/invoices"
            icon="card"
            tone="cobalt"
            name={t('menu.invoices')}
            about={t('patient.home.about.invoices')}
          />
          <Tile
            href="/messages"
            icon="gear"
            tone="emerald"
            name={t('menu.settings')}
            about={t('patient.home.about.settings')}
          />
        </ul>
      </nav>
    </>
  );
}

interface TileProps {
  /** Without one it opens the conversation with the assistant. */
  href?: string;
  icon: IconName;
  tone: Tone;
  name: string;
  about: string;
}

function Tile({ href, icon, tone, name, about }: Readonly<TileProps>) {
  const inside: ReactNode = (
    <>
      <Star icon={icon} tone={tone} size={76} />
      <span>
        <strong>{name}</strong>
        {about}
      </span>
    </>
  );
  return (
    <li>
      {href ? (
        <Link className={styles.tile} href={href}>
          {inside}
        </Link>
      ) : (
        <AssistantTile className={styles.tile}>{inside}</AssistantTile>
      )}
    </li>
  );
}
