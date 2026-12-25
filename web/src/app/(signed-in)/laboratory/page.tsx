import type { ReactNode } from 'react';
import { Card, Row } from '@/components/card';
import { Icon } from '@/components/icon';
import { Item, Items } from '@/components/items';
import { PageHead } from '@/components/page-head';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import { Star, type Tone } from '@/components/star';
import { clock } from '@/lib/clock';
import { testsWaiting, type WaitingTest } from '@/lib/lab';
import { pageNumber } from '@/lib/pages';
import { named } from '@/lib/terms';
import { allWords, titled } from '@/lib/words';
import type { Speak } from '@/words/speak';
import styles from './laboratory.module.css';

export const generateMetadata = () => titled('laboratory');

/** Every test of every patient that still waits for its result. lab-service decides who may see it. */
export default async function Laboratory({ searchParams }: PageProps<'/laboratory'>) {
  const [{ page }, t] = await Promise.all([searchParams, allWords()]);
  const answer = await testsWaiting(pageNumber(page));
  return (
    <>
      <PageHead title={t('titles.laboratory')} about={t('doctor.laboratory.about')} />
      {!answer.ok && <ProblemNote problem={answer.problem} />}
      {answer.ok && answer.data.tests.length === 0 && (
        <Card>
          <Row>
            <Star icon="check" tone="emerald" />
            <p>{t('doctor.laboratory.none')}</p>
          </Row>
        </Card>
      )}
      {answer.ok && answer.data.tests.length > 0 && (
        <Card tight>
          <Items>
            {answer.data.tests.map((test) => (
              <Waiting key={test.id} test={test} />
            ))}
          </Items>
        </Card>
      )}
      {answer.ok && (
        <Pager
          page={answer.data.page}
          totalPages={answer.data.totalPages}
          hrefFor={(number) => `/laboratory?page=${number}`}
        />
      )}
    </>
  );
}

const LOOK: Record<WaitingTest['priority'], { tone: Tone; edge?: Tone }> = {
  STAT: { tone: 'red' },
  URGENT: { tone: 'saffron' },
  ROUTINE: { tone: 'white', edge: 'cobalt' },
};

async function Waiting({
  test: { patientId, patientName, display, priority, orderedAt },
}: Readonly<{ test: WaitingTest }>) {
  const [t, times] = await Promise.all([allWords(), clock()]);
  return (
    <Item
      href={`/records/${patientId}`}
      shade={priority === 'STAT' ? 'red' : undefined}
      lead={<Star icon="flask" {...LOOK[priority]} size={56} />}
      title={t.rich('doctor.laboratory.entry', {
        name: patientName ?? t('common.nameMissing'),
        test: named(display, (term) => t(`terms.${term}`)),
        who: (chunks: ReactNode) => <bdi>{chunks}</bdi>,
      })}
      about={
        <>
          {t('doctor.laboratory.ordered', {
            when: t('common.at', { day: times.day(orderedAt), time: times.time(orderedAt) }),
          })}
          {'. '}
          {waitingFor(orderedAt, t)}
        </>
      }
    >
      <strong className={styles.priority}>{t(`priority.${priority}`)}</strong>
      <Icon name="forward" />
    </Item>
  );
}

const HOUR = 3_600_000;
const DAY = 24 * HOUR;

/** How long it waits, in whole hours or days. */
function waitingFor(orderedAt: string, t: Speak): string {
  const waited = Date.now() - Date.parse(orderedAt);
  if (waited >= DAY) {
    return t('doctor.laboratory.days', { count: Math.floor(waited / DAY) });
  }
  return waited >= HOUR
    ? t('doctor.laboratory.hours', { count: Math.floor(waited / HOUR) })
    : t('doctor.laboratory.new');
}
