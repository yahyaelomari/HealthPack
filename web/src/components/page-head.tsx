import Link from 'next/link';
import type { ReactNode } from 'react';
import { Icon } from './icon';
import styles from './page-head.module.css';

export interface Back {
  href: string;
  label: string;
}

/** The top of a page: what it is, the way back, and what can be done here. */
export function PageHead({
  title,
  about,
  back,
  lead,
  children,
}: Readonly<{ title: ReactNode; about?: ReactNode; back?: Back; lead?: ReactNode; children?: ReactNode }>) {
  return (
    <div className={styles.head}>
      <div className={styles.words}>
        {back && <BackLink {...back} />}
        <div className={styles.name}>
          {lead}
          <div>
            <h1>{title}</h1>
            {about && <div className={styles.about}>{about}</div>}
          </div>
        </div>
      </div>
      {children && <div className={styles.actions}>{children}</div>}
    </div>
  );
}

export function BackLink({ href, label }: Readonly<Back>) {
  return (
    <Link className={styles.back} href={href}>
      <Icon name="back" />
      {label}
    </Link>
  );
}
