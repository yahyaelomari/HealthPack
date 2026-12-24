import type { Metadata } from 'next';
import { NotLinked } from '@/components/not-linked';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import { SettingsTabs } from '@/components/tabs';
import { answerTo, identity } from '@/lib/gateway';
import { me } from '@/lib/me';
import { pageNumber } from '@/lib/pages';
import { settings } from '@/lib/settings';
import { clinicTimes } from '@/lib/times';
import { AssistantConsent } from './assistant-consent';
import styles from './privacy.module.css';

export const metadata: Metadata = { title: 'Your privacy' };

export default async function Privacy({ searchParams }: PageProps<'/privacy'>) {
  const [who, { page }] = await Promise.all([me(), searchParams]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const { patientId } = who.data;
  if (!patientId) {
    return <NotLinked roles={who.data.roles} />;
  }
  const [now, history] = await Promise.all([
    answerTo(identity().GET('/api/v1/consents', { params: { query: { patientId } } })),
    answerTo(
      identity().GET('/api/v1/consents/history', { params: { query: { patientId, page: pageNumber(page), size: 10 } } }),
    ),
  ]);
  const times = clinicTimes(settings().clinicTimeZone);
  const moment = (instant: string) => `${times.day(instant)}, ${times.time(instant)}`;
  const assistant = now.ok ? now.data.find(({ scope }) => scope === 'AI_ASSISTANT') : undefined;
  return (
    <>
      <SettingsTabs current="/privacy" />
      <h1>Your privacy</h1>
      <p>You decide who may read your record beyond the people who treat you.</p>
      {now.ok ? (
        <AssistantConsent
          granted={assistant?.granted ?? false}
          since={assistant?.since ? moment(assistant.since) : null}
        />
      ) : (
        <ProblemNote problem={now.problem} />
      )}
      {history.ok && history.data.content.length > 0 && (
        <section aria-labelledby="history">
          <h2 id="history">What you decided before</h2>
          <ul className={styles.history}>
            {history.data.content.map(({ id, grantedAt, withdrawnAt }) => (
              <li key={id}>
                Allowed on {moment(grantedAt)}
                {withdrawnAt ? ` and stopped on ${moment(withdrawnAt)}` : ', still allowed'}
              </li>
            ))}
          </ul>
          <Pager
            page={history.data.page.number}
            totalPages={history.data.page.totalPages}
            hrefFor={(number) => `/privacy?page=${number}`}
          />
        </section>
      )}
      {!history.ok && <ProblemNote problem={history.problem} />}
    </>
  );
}
