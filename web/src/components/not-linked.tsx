import Link from 'next/link';
import type { Role } from '@/lib/me';
import { words } from '@/lib/words';
import button from './button.module.css';
import styles from './not-linked.module.css';

/** Instead of a patient's page, for a login that doesn't stand for a patient. */
export async function NotLinked({ roles }: Readonly<{ roles: Role[] }>) {
  const t = await words('notLinked');
  const isPatient = roles.includes('PATIENT');
  return (
    <div className={styles.notice}>
      <div className={styles.picture} />
      <div className={styles.words}>
        <h1>{t(isPatient ? 'title' : 'notPatient')}</h1>
        <p>{t(isPatient ? 'text' : 'notPatientText')}</p>
        {isPatient && (
          <Link className={button.main} href="/" prefetch={false}>
            {t('again')}
          </Link>
        )}
      </div>
    </div>
  );
}
