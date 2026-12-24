import { settings } from '@/lib/settings';
import styles from './preview-note.module.css';

/** On every page of the preview, so that nobody takes it for the real system. */
export function PreviewNote() {
  const { url } = settings().contact;
  return (
    <aside className={styles.note} aria-label="About this preview">
      <p>
        <strong>Preview</strong> Simulated data, only in this browser.
        {url && (
          <>
            {' '}
            <a href={url}>Ask for the real system</a>
          </>
        )}
      </p>
      {/* A plain link, because the page before the login has a policy of its own */}
      <a href="/login/visitor">Be somebody else</a>
      <form action="/login/start-over" method="post">
        <button type="submit">Start over</button>
      </form>
    </aside>
  );
}
