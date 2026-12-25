import { settings } from '@/lib/settings';
import { words } from '@/lib/words';
import styles from './preview-note.module.css';

/** On every page of the preview, so that nobody takes it for the real system. */
export async function PreviewNote() {
  const { url } = settings().contact;
  const t = await words('frame.preview');
  return (
    <aside className={styles.note} aria-label={t('label')}>
      <p>
        <strong>{t('name')}</strong> {t('text')}
      </p>
      {url && <a href={url}>{t('contact')}</a>}
      {/* A plain link, because the page before the login has a policy of its own */}
      <a href="/login/visitor">{t('other')}</a>
      <form action="/login/start-over" method="post">
        <button type="submit">{t('startOver')}</button>
      </form>
    </aside>
  );
}
