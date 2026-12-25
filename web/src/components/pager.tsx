import Link from 'next/link';
import { words } from '@/lib/words';
import button from './button.module.css';
import styles from './pager.module.css';

/** The way through a long list. `page` counts from 0, as the services do; people see it from 1. */
export async function Pager({
  page,
  totalPages,
  hrefFor,
}: Readonly<{ page: number; totalPages: number; hrefFor: (number: number) => string }>) {
  if (totalPages <= 1) {
    return null;
  }
  const t = await words('pager');
  const shown = page + 1;
  return (
    <nav className={styles.pager} aria-label={t('label')}>
      {page > 0 && (
        <Link className={button.quiet} href={hrefFor(shown - 1)}>
          {t('before')}
        </Link>
      )}
      <span>{t('where', { page: shown, pages: totalPages })}</span>
      {shown < totalPages && (
        <Link className={button.quiet} href={hrefFor(shown + 1)}>
          {t('after')}
        </Link>
      )}
    </nav>
  );
}
