import { Card } from '@/components/card';
import { NotLinked } from '@/components/not-linked';
import { PageHead } from '@/components/page-head';
import { ProblemNote } from '@/components/problem-note';
import { NameStar, toneOf } from '@/components/star';
import { appointmentsOf } from '@/lib/appointments';
import { me } from '@/lib/me';
import { titled, words } from '@/lib/words';
import { FindSomeone } from '../find-someone';
import { WriteTo } from '../chat-buttons';
import styles from '../chat.module.css';

export const generateMetadata = () => titled('chatNew');

/**
 * A practitioner can write to every patient of the clinic, and a patient to those they have an appointment with.
 * Somebody can be both.
 */
export default async function NewChat() {
  const [who, t] = await Promise.all([me(), words('chat')]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const { patientId, practitionerId, roles } = who.data;
  if (!patientId && !practitionerId) {
    return <NotLinked roles={roles} />;
  }
  return (
    <>
      <PageHead
        title={t('new.title')}
        about={practitionerId ? undefined : t('new.about')}
        back={{ href: '/chat', label: t('room.all') }}
      />
      {practitionerId && <FindSomeone />}
      {practitionerId && patientId && <p>{t('new.about')}</p>}
      {patientId && <MyPractitioners patientId={patientId} />}
    </>
  );
}

async function MyPractitioners({ patientId }: Readonly<{ patientId: string }>) {
  const [answer, t] = await Promise.all([appointmentsOf(patientId, 0), words('chat')]);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const names = new Map(
    answer.data.appointments.map((one) => [one.practitionerId, one.practitionerName ?? t('names.practitioner')]),
  );
  if (names.size === 0) {
    return (
      <Card>
        <p>{t('new.none')}</p>
      </Card>
    );
  }
  return (
    <ul className={styles.people}>
      {[...names].map(([practitionerId, name]) => (
        <li key={practitionerId}>
          <Card>
            <div className={styles.person}>
              <NameStar name={name} tone={toneOf(practitionerId)} size={76} />
              <h2>
                <bdi>{name}</bdi>
              </h2>
              <WriteTo whom={{ practitionerId }} label={t('new.write')} about={t('new.writeTo', { name })} look="main" />
            </div>
          </Card>
        </li>
      ))}
    </ul>
  );
}
