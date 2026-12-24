'use client';

import { useActionState } from 'react';
import button from '@/components/button.module.css';
import styles from '@/components/fields.module.css';
import { ProblemNote } from '@/components/problem-note';
import { linkLogin } from './link-login-action';

/** Keycloak has the logins and the services have the people. This says which belong together. */
export function LinkLogin({ type, targetId }: Readonly<{ type: 'PATIENT' | 'PRACTITIONER'; targetId: string }>) {
  const [result, link, busy] = useActionState(linkLogin.bind(null, type, targetId), null);
  return (
    <form className={styles.form} action={link} aria-labelledby="login">
      <h2 id="login">Login</h2>
      <p>To give this person a login, make a user for them in Keycloak and copy its ID here.</p>
      <div className={styles.fields}>
        <label>
          ID of the user
          <input name="subject" maxLength={64} autoComplete="off" required />
        </label>
      </div>
      {result?.linked === false && <ProblemNote problem={result.problem} />}
      <div className={styles.end}>
        <button className={button.quiet} type="submit" disabled={busy}>
          Link this login
        </button>
        <p role="status">{result?.linked && !busy && 'Linked'}</p>
      </div>
    </form>
  );
}
