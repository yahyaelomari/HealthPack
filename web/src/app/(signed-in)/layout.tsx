import type { ReactNode } from 'react';
import { Navigation } from '@/components/navigation';
import { ProblemNote } from '@/components/problem-note';
import { me } from '@/lib/me';
import { settings } from '@/lib/settings';
import { LabAlerts } from './lab-alerts';
import { PreviewNote } from './preview-note';
import styles from './layout.module.css';

export default async function SignedIn({ children }: Readonly<{ children: ReactNode }>) {
  const who = await me();
  const { chatUrl, demo, preview } = settings();
  return (
    <>
      <a className={styles.skip} href="#content">
        Skip to the content
      </a>
      <header className={styles.header}>
        <div className={styles.bar}>
          <span className={styles.brand}>HealthPack</span>
          {who.ok && <Navigation roles={who.data.roles} />}
          <form className={styles.logout} action="/logout" method="post">
            {who.ok && <span className={styles.name}>{who.data.username}</span>}
            <button type="submit">Log out</button>
          </form>
        </div>
      </header>
      {demo && (
        <p className={styles.demo} role="note">
          This is a demo with invented people. Others can read what you write here, and all of it is thrown away regularly.
        </p>
      )}
      {preview && <PreviewNote />}
      {who.ok && who.data.practitionerId && <LabAlerts address={preview ? '' : chatUrl} />}
      <main id="content" className={styles.content}>
        {who.ok ? children : <ProblemNote problem={who.problem} />}
      </main>
    </>
  );
}
