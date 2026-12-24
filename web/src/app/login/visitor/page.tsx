import type { Metadata } from 'next';
import { notFound } from 'next/navigation';
import { returnPath } from '@/lib/return-to';
import { settings } from '@/lib/settings';
import { VISITOR_LOGINS, VISITOR_PASSWORD } from '@/lib/visitors';
import styles from './visitor.module.css';

export const metadata: Metadata = { title: 'Try the demo' };

/** Where a demo sends people who aren't logged in. Without it they would stand before a login form and know no login. */
export default async function Visitor({ searchParams }: PageProps<'/login/visitor'>) {
  if (!settings().demo) {
    notFound();
  }
  const { returnTo } = await searchParams;
  const back = returnPath(typeof returnTo === 'string' ? returnTo : null);
  return (
    <main className={styles.page}>
      <h1>HealthPack</h1>
      <p>One system for a whole clinic: appointments, visits, lab results, prescriptions, payments and chat.</p>
      <p>
        This is a demo with invented people. Choose who you want to be, and type this password on the next page:{' '}
        <strong className={styles.password}>{VISITOR_PASSWORD}</strong>
      </p>
      <ul className={styles.logins}>
        {VISITOR_LOGINS.map(({ username, title, about }) => (
          <li key={username} className={styles.login}>
            <h2>{title}</h2>
            <p>{about}</p>
            <p>
              Login: <strong>{username}</strong>
            </p>
            {/* A plain link: the login leaves this app, which Next.js can't do within a page. */}
            <a className={styles.enter} href={`/login?${new URLSearchParams({ as: username, returnTo: back })}`}>
              Log in as {username}
            </a>
          </li>
        ))}
      </ul>
      <p>To see the chat from both sides, log in as the doctor here and as the patient in a private window.</p>
      <p>Others can read what you write, so don’t type anything real. Everything is thrown away regularly.</p>
    </main>
  );
}
