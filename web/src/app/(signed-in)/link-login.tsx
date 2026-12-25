'use client';

import { useActionState } from 'react';
import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import styles from '@/components/closed-form.module.css';
import { ProblemNote } from '@/components/problem-note';
import { linkLogin, type LinkType, takeLoginAway } from './link-login-action';

/** Keycloak has the logins and the services have the people. This says which belong together. */
export function LinkLogin({ type, targetId }: Readonly<{ type: LinkType; targetId: string }>) {
  const t = useTranslations('office.login');
  const [result, link, busy] = useActionState(linkLogin.bind(null, type, targetId), null);
  return (
    <form className={styles.fields} action={link}>
      <p>{t('how')}</p>
      <label htmlFor="subject">{t('id')}</label>
      <input id="subject" name="subject" maxLength={64} autoComplete="off" dir="ltr" required />
      {result?.linked === false && <ProblemNote problem={result.problem} />}
      <button className={button.quiet} type="submit" disabled={busy}>
        {t('link')}
      </button>
    </form>
  );
}

/** Closed at first, and it says what follows, because it follows at once. */
export function TakeLoginAway({
  linkId,
  type,
  targetId,
}: Readonly<{ linkId: string; type: LinkType; targetId: string }>) {
  const t = useTranslations('office.login');
  const [problem, take, busy] = useActionState(takeLoginAway.bind(null, linkId, type, targetId), null);
  return (
    <details className={styles.closed} open={problem ? true : undefined}>
      <summary>{t('start')}</summary>
      <form action={take}>
        <p>{t(type)}</p>
        {problem && <ProblemNote problem={problem} />}
        <button className={button.danger} type="submit" disabled={busy}>
          {t('sure')}
        </button>
      </form>
    </details>
  );
}
