import { Card, Columns } from '@/components/card';
import { NotLinked } from '@/components/not-linked';
import { PageHead } from '@/components/page-head';
import { ProblemNote } from '@/components/problem-note';
import { Star } from '@/components/star';
import { SettingsTabs } from '@/components/tabs';
import { answerTo, notifications } from '@/lib/gateway';
import { me } from '@/lib/me';
import { allWords, titled } from '@/lib/words';
import { BrowserMessages } from './browser-messages';
import styles from './messages.module.css';
import { PreferencesForm } from './preferences-form';

export const generateMetadata = () => titled('messages');

export default async function Messages() {
  const who = await me();
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const { patientId } = who.data;
  if (!patientId) {
    return <NotLinked roles={who.data.roles} />;
  }
  const [answer, t] = await Promise.all([
    answerTo(
      notifications().GET('/api/v1/notifications/preferences/{patientId}', { params: { path: { patientId } } }),
    ),
    allWords(),
  ]);
  const quietEnd = answer.ok && answer.data.quietStart !== null ? answer.data.quietEnd : null;
  return (
    <>
      <PageHead title={t('tabs.settings')} />
      <SettingsTabs current="/messages" />
      <Columns
        main={
          <Card>
            <p className={styles.about}>{t('patient.messages.about')}</p>
            {answer.ok ? <PreferencesForm preferences={answer.data} /> : <ProblemNote problem={answer.problem} />}
          </Card>
        }
        aside={
          <>
            {quietEnd && (
              <Card>
                <div className={styles.quiet}>
                  <Star icon="moon" tone="cobalt" size={64} />
                  <div>
                    <h2>{t('patient.messages.quietUntil', { time: quietEnd.slice(0, 5) })}</h2>
                    <p>{t('patient.messages.quietText')}</p>
                  </div>
                </div>
              </Card>
            )}
            <BrowserMessages />
          </>
        }
      />
    </>
  );
}
