import { Card } from '@/components/card';
import { NotLinked } from '@/components/not-linked';
import { PageHead } from '@/components/page-head';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import { SettingsTabs } from '@/components/tabs';
import { clock } from '@/lib/clock';
import { answerTo, identity } from '@/lib/gateway';
import { me } from '@/lib/me';
import { pageNumber } from '@/lib/pages';
import { allWords, titled } from '@/lib/words';
import { AssistantConsent } from './assistant-consent';
import styles from './privacy.module.css';

export const generateMetadata = () => titled('privacy');

export default async function Privacy({ searchParams }: PageProps<'/privacy'>) {
  const [who, { page }] = await Promise.all([me(), searchParams]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const { patientId } = who.data;
  if (!patientId) {
    return <NotLinked roles={who.data.roles} />;
  }
  const [now, history, t, times] = await Promise.all([
    answerTo(identity().GET('/api/v1/consents', { params: { query: { patientId } } })),
    answerTo(
      identity().GET('/api/v1/consents/history', { params: { query: { patientId, page: pageNumber(page), size: 10 } } }),
    ),
    allWords(),
    clock(),
  ]);
  const moment = (instant: string) => t('common.at', { day: times.day(instant), time: times.time(instant) });
  const assistant = now.ok ? now.data.find(({ scope }) => scope === 'AI_ASSISTANT') : undefined;
  return (
    <>
      <PageHead title={t('tabs.settings')} />
      <SettingsTabs current="/privacy" />
      <p className={styles.about}>{t('patient.privacy.about')}</p>
      {now.ok ? (
        <AssistantConsent
          granted={assistant?.granted ?? false}
          since={assistant?.since ? moment(assistant.since) : null}
        />
      ) : (
        <ProblemNote problem={now.problem} />
      )}
      {history.ok && history.data.content.length > 0 && (
        <Card title={t('patient.privacy.before')}>
          <ul className={styles.history}>
            {history.data.content.map(({ id, grantedAt, withdrawnAt }) => (
              <li key={id}>
                {withdrawnAt
                  ? t('patient.privacy.stopped', { from: moment(grantedAt), until: moment(withdrawnAt) })
                  : t('patient.privacy.still', { from: moment(grantedAt) })}
              </li>
            ))}
          </ul>
          <Pager
            page={history.data.page.number}
            totalPages={history.data.page.totalPages}
            hrefFor={(number) => `/privacy?page=${number}`}
          />
        </Card>
      )}
      {!history.ok && <ProblemNote problem={history.problem} />}
    </>
  );
}
