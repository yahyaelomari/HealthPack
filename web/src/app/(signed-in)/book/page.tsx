import Link from 'next/link';
import button from '@/components/button.module.css';
import { Card } from '@/components/card';
import { PageHead } from '@/components/page-head';
import { ProblemNote } from '@/components/problem-note';
import { NameStar, toneOf } from '@/components/star';
import { WeekPicker } from '@/components/week-picker';
import { practitioner, practitioners } from '@/lib/appointments';
import { allWords, titled } from '@/lib/words';
import { book } from './actions';
import styles from './page.module.css';
import { Steps } from './steps';

export const generateMetadata = () => titled('book');

export default async function Book({ searchParams }: PageProps<'/book'>) {
  const { practitioner: id, from } = await searchParams;
  return typeof id === 'string' ? <PickTime id={id} from={from} /> : <PickPractitioner />;
}

async function PickPractitioner() {
  const [answer, t] = await Promise.all([practitioners(), allWords()]);
  return (
    <>
      <PageHead title={t('patient.book.who')} />
      {!answer.ok && <ProblemNote problem={answer.problem} />}
      {answer.ok && answer.data.length === 0 && (
        <Card>
          <p>{t('patient.book.nobody')}</p>
        </Card>
      )}
      {answer.ok && answer.data.length > 0 && (
        <>
          <Steps
            at={0}
            says={[t('patient.book.steps.choose'), t('patient.book.steps.time'), t('patient.book.steps.words')]}
          />
          <ul className={styles.list}>
            {answer.data.map(({ id, fullName, specialty }) => (
              <li key={id}>
                <Card>
                  <div className={styles.who}>
                    <NameStar name={fullName} tone={toneOf(id)} size={84} />
                    <div>
                      <h2>
                        <bdi>{fullName}</bdi>
                      </h2>
                      <p>{t(`specialty.${specialty}`)}</p>
                    </div>
                  </div>
                  <Link
                    className={`${button.main} ${styles.times}`}
                    href={`/book?practitioner=${id}`}
                    aria-label={t('patient.book.timesOf', { name: fullName })}
                  >
                    {t('patient.book.times')}
                  </Link>
                </Card>
              </li>
            ))}
          </ul>
        </>
      )}
    </>
  );
}

async function PickTime({ id, from }: Readonly<{ id: string; from: unknown }>) {
  const [who, t] = await Promise.all([practitioner(id), allWords()]);
  return (
    <>
      <PageHead title={t('patient.book.when')} back={{ href: '/book', label: t('patient.book.other') }} />
      {who.ok ? (
        <>
          <Steps
            at={1}
            says={[
              <>
                <bdi>{who.data.fullName}</bdi>
                {t('common.comma')}
                {t(`specialty.${who.data.specialty}`)}
              </>,
              t('patient.book.steps.choose'),
              t('patient.book.steps.words'),
            ]}
          />
          <WeekPicker
            practitioner={who.data}
            from={from}
            hrefFor={(day) => `/book?practitioner=${id}&from=${day}`}
            finish={book}
            finishLabel={t('patient.book.this')}
            asksForReason
          />
        </>
      ) : (
        <ProblemNote problem={who.problem} />
      )}
    </>
  );
}
