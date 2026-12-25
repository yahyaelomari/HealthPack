import button from '@/components/button.module.css';
import { Card } from '@/components/card';
import { Icon, type IconName } from '@/components/icon';
import { NotLinked } from '@/components/not-linked';
import { PageHead } from '@/components/page-head';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import { Star, type Tone } from '@/components/star';
import { RecordTabs } from '@/components/tabs';
import { clock } from '@/lib/clock';
import { documentsOf, type StoredDocument } from '@/lib/documents';
import { me } from '@/lib/me';
import { pageNumber } from '@/lib/pages';
import { ownProblem } from '@/lib/problems';
import { capital } from '@/lib/times';
import { allWords, titled } from '@/lib/words';
import styles from './page.module.css';

export const generateMetadata = () => titled('documents');

const LOOK: Record<StoredDocument['type'], { icon: IconName; tone: Tone }> = {
  APPOINTMENT_CONFIRMATION: { icon: 'calendar', tone: 'emerald' },
  LAB_REPORT: { icon: 'flask', tone: 'red' },
  PRESCRIPTION: { icon: 'pill', tone: 'saffron' },
  INVOICE: { icon: 'card', tone: 'cobalt' },
  RECEIPT: { icon: 'check', tone: 'cobalt' },
};

export default async function Documents({ searchParams }: PageProps<'/documents'>) {
  const [who, { page, problem }] = await Promise.all([me(), searchParams]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  if (!who.data.patientId) {
    return <NotLinked roles={who.data.roles} />;
  }
  const [answer, t, times] = await Promise.all([
    documentsOf(who.data.patientId, pageNumber(page)),
    allWords(),
    clock(),
  ]);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { documents, page: shown, totalPages } = answer.data;
  const someSigned = documents.some(({ signed }) => signed);
  return (
    <>
      <PageHead title={t('patient.record.title')} />
      <RecordTabs current="/documents" />
      {problem !== undefined && <ProblemNote problem={await ownProblem(503, 'fileNotOpened')} />}
      {documents.length === 0 ? (
        <Card>
          <p>{t('patient.documents.none')}</p>
        </Card>
      ) : (
        <>
          {someSigned && <p className={styles.about}>{t('patient.documents.signed')}</p>}
          <ul className={styles.list}>
            {documents.map(({ id, type, createdAt, signed }) => {
              const name = t(`documentType.${type}`);
              const date = times.day(createdAt);
              return (
                <li key={id}>
                  <Card>
                    <div className={styles.document}>
                      <Star {...LOOK[type]} size={60} />
                      <div>
                        <h2>{name}</h2>
                        <p>{capital(someSigned && !signed ? t('patient.documents.notSigned', { date }) : date)}</p>
                      </div>
                      {/* A plain link: the answer is a file, not a page of this app */}
                      <a
                        className={button.quiet}
                        href={`/documents/${id}/file`}
                        aria-label={t('patient.documents.download', { name, date })}
                      >
                        <Icon name="download" />
                      </a>
                    </div>
                  </Card>
                </li>
              );
            })}
          </ul>
        </>
      )}
      <Pager page={shown} totalPages={totalPages} hrefFor={(number) => `/documents?page=${number}`} />
    </>
  );
}
