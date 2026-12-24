import type { Metadata } from 'next';
import { cookies } from 'next/headers';
import { notFound, redirect } from 'next/navigation';
import { returnPath } from '@/lib/return-to';
import { readSession } from '@/lib/session';
import { settings } from '@/lib/settings';
import { PREVIEW_LOGINS, VISITOR_LOGINS, VISITOR_PASSWORD } from '@/lib/visitors';
import { realSite } from '@/preview/real-site';
import { BeforePreview } from './before-preview';
import styles from './visitor.module.css';

export const metadata: Metadata = { title: 'Try HealthPack' };

/** Where a demo sends people who aren't logged in. Without it they would stand before a login form and know no login. */
export default async function Visitor({ searchParams }: PageProps<'/login/visitor'>) {
  const { demo, preview, contact } = settings();
  if (!demo && !preview) {
    notFound();
  }
  const { returnTo } = await searchParams;
  const back = returnPath(typeof returnTo === 'string' ? returnTo : null);
  const explain = preview && (await arriveInPreview());
  return (
    <main className={styles.page}>
      {explain && <BeforePreview contactUrl={contact.url} phones={contact.phones} />}
      <h1>HealthPack</h1>
      <p>One system for a whole clinic: appointments, visits, lab results, prescriptions, payments and chat.</p>
      {preview ? (
        <p>This is a preview with invented people. Choose who you want to be.</p>
      ) : (
        <p>
          This is a demo with invented people. Choose who you want to be, and type this password on the next page:{' '}
          <strong className={styles.password}>{VISITOR_PASSWORD}</strong>
        </p>
      )}
      <ul className={styles.logins}>
        {(preview ? PREVIEW_LOGINS : VISITOR_LOGINS).map(({ username, title, about }) => (
          <li key={username} className={styles.login}>
            <h2>{title}</h2>
            <p>{about}</p>
            {!preview && (
              <p>
                Login: <strong>{username}</strong>
              </p>
            )}
            {/* A plain link: the login leaves this app, which Next.js can't do within a page. */}
            <a className={styles.enter} href={`/login?${new URLSearchParams({ as: username, returnTo: back })}`}>
              {preview ? `Continue as ${title.toLowerCase()}` : `Log in as ${username}`}
            </a>
          </li>
        ))}
      </ul>
      {preview ? (
        <p>What you do as one of them, the others see. It stays in this browser and is gone after a day.</p>
      ) : (
        <>
          <p>To see the chat from both sides, log in as the doctor here and as the patient in a private window.</p>
          <p>Others can read what you write, so don’t type anything real. Everything is thrown away regularly.</p>
        </>
      )}
    </main>
  );
}

/** Whether the visitor still has to be told that this isn't the real system. When that one is on, they are led to it. */
async function arriveInPreview(): Promise<boolean> {
  const jar = await cookies();
  // Whoever is in the preview already stays there
  const address = (await readSession(jar)) ? null : await realSite();
  if (address) {
    redirect(address);
  }
  return !jar.get('preview-understood');
}
