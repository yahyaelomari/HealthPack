import Link from 'next/link';
import button from './button.module.css';
import styles from './pager.module.css';

/** The way through a long list. `page` counts from 0, as the services do; people see it from 1. */
export function Pager({
  page,
  totalPages,
  hrefFor,
}: Readonly<{ page: number; totalPages: number; hrefFor: (number: number) => string }>) {
  if (totalPages <= 1) {
    return null;
  }
  const shown = page + 1;
  return (
    <nav className={styles.pager} aria-label="Pages">
      {page > 0 && (
        <Link className={button.quiet} href={hrefFor(shown - 1)}>
          Newer
        </Link>
      )}
      <span>
        Page {shown} of {totalPages}
      </span>
      {shown < totalPages && (
        <Link className={button.quiet} href={hrefFor(shown + 1)}>
          Older
        </Link>
      )}
    </nav>
  );
}
