import Link from 'next/link';
import type { ReactNode } from 'react';
import { Icon } from '@/components/icon';
import { LanguageSwitch } from '@/components/language-switch';
import { Logo } from '@/components/logo';
import { Navigation } from '@/components/navigation';
import { ProblemNote } from '@/components/problem-note';
import { me, type Role } from '@/lib/me';
import { settings } from '@/lib/settings';
import { words } from '@/lib/words';
import { LabAlerts } from './lab-alerts';
import { PreviewNote } from './preview-note';
import styles from './layout.module.css';

export default async function SignedIn({ children }: Readonly<{ children: ReactNode }>) {
  const who = await me();
  const { chatUrl, demo, preview } = settings();
  const t = await words('frame');
  return (
    <div data-role={who.ok ? coloursOf(who.data.roles) : undefined}>
      <a className={styles.skip} href="#content">
        {t('skip')}
      </a>
      <header className={styles.header}>
        <div className={styles.wall} />
        <div className={styles.bar}>
          <Link className={styles.brand} href="/" prefetch={false}>
            <Logo />
          </Link>
          {who.ok && <Navigation roles={who.data.roles} />}
          <div className={styles.end}>
            <LanguageSwitch menu />
            {who.ok && <bdi className={styles.name}>{who.data.username}</bdi>}
            <form action="/logout" method="post">
              <button className={styles.logout} type="submit">
                <Icon name="door" />
                <span>{t('logOut')}</span>
              </button>
            </form>
          </div>
        </div>
      </header>
      {demo && (
        <p className={styles.demo} role="note">
          <Icon name="alert" />
          {t('demo')}
        </p>
      )}
      {preview && <PreviewNote />}
      {who.ok && who.data.practitionerId && <LabAlerts address={preview ? '' : chatUrl} />}
      <main id="content" className={styles.content}>
        {who.ok ? children : <ProblemNote problem={who.problem} />}
      </main>
    </div>
  );
}

const COLOURS = [
  ['PRACTITIONER', 'practitioner'],
  ['PHARMACIST', 'pharmacist'],
  ['ADMIN', 'admin'],
  ['PATIENT', 'patient'],
] as const;

/** Whose colours the pages have. Somebody who works here and is a patient too sees the colours of their work. */
function coloursOf(roles: Role[]) {
  return COLOURS.find(([role]) => roles.includes(role))?.[1];
}
