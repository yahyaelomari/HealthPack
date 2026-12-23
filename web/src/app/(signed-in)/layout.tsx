import type { ReactNode } from 'react';
import { Navigation } from '@/components/navigation';
import { ProblemNote } from '@/components/problem-note';
import { me } from '@/lib/me';
import { settings } from '@/lib/settings';
import { LabAlerts } from './lab-alerts';
import styles from './layout.module.css';

export default async function SignedIn({ children }: Readonly<{ children: ReactNode }>) {
  const who = await me();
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
      {who.ok && who.data.practitionerId && <LabAlerts address={settings().chatUrl} />}
      <main id="content" className={styles.content}>
        {who.ok ? children : <ProblemNote problem={who.problem} />}
      </main>
    </>
  );
}
