import { ProblemNote } from '@/components/problem-note';
import { clock } from '@/lib/clock';
import { answerTo, identity } from '@/lib/gateway';
import { words } from '@/lib/words';
import { LinkLogin, TakeLoginAway } from './link-login';
import type { LinkType } from './link-login-action';
import styles from './login-card.module.css';
import { StarCard } from './star-card';

/** The login of a patient or a practitioner: which one it is, or how to give them one. */
export async function LoginCard({ type, targetId }: Readonly<{ type: LinkType; targetId: string }>) {
  const [answer, t, times] = await Promise.all([
    answerTo(identity().GET('/api/v1/identity/links', { params: { query: { type, targetId } } })),
    words('office.login'),
    clock(),
  ]);
  const link = answer.ok ? answer.data[0] : undefined;
  return (
    <StarCard icon="key" tone="cobalt" title={t('title')}>
      {/* The card changes by itself after a login was connected or taken away */}
      <div className={styles.state} aria-live="polite">
        {!answer.ok && <ProblemNote problem={answer.problem} />}
        {link && (
          <>
            <p>{t('since', { date: times.day(link.createdAt) })}</p>
            <p className={styles.user}>
              {t('user')} <code dir="ltr">{link.subject}</code>
            </p>
            <TakeLoginAway linkId={link.id} type={type} targetId={targetId} />
          </>
        )}
        {answer.ok && !link && <LinkLogin type={type} targetId={targetId} />}
      </div>
    </StarCard>
  );
}
