import { cookies } from 'next/headers';
import { notFound, redirect } from 'next/navigation';
import button from '@/components/button.module.css';
import { Icon } from '@/components/icon';
import { LanguageSwitch } from '@/components/language-switch';
import { Logo } from '@/components/logo';
import { Star } from '@/components/star';
import { returnPath } from '@/lib/return-to';
import { readSession } from '@/lib/session';
import { settings } from '@/lib/settings';
import { PREVIEW_LOGINS, VISITOR_LOGINS, VISITOR_PASSWORD } from '@/lib/visitors';
import { titled, words } from '@/lib/words';
import { realSite } from '@/preview/real-site';
import { BeforePreview } from './before-preview';
import { PIECES } from './pieces';
import styles from './visitor.module.css';

export const generateMetadata = () => titled('visitor');

/** Where a demo sends people who aren't logged in. Without it they would stand before a login form and know no login. */
export default async function Visitor({ searchParams }: PageProps<'/login/visitor'>) {
  const { demo, preview, contact } = settings();
  if (!demo && !preview) {
    notFound();
  }
  const { returnTo } = await searchParams;
  const back = returnPath(typeof returnTo === 'string' ? returnTo : null);
  const explain = preview && (await arriveInPreview());
  const t = await words('start');
  return (
    <>
      {explain && <BeforePreview contactUrl={contact.url} phones={contact.phones} />}
      <header className={styles.top}>
        <Logo />
        <nav className={styles.parts} aria-label={t('parts.label')}>
          <a href="#pieces">{t('parts.pieces')}</a>
          <a href="#who">{t('parts.try')}</a>
          {contact.url && <a href={contact.url}>{t('parts.contact')}</a>}
        </nav>
        <LanguageSwitch />
      </header>
      <main>
        <section className={styles.welcome}>
          <div className={styles.words}>
            <h1>{t('title')}</h1>
            <p>{t('about')}</p>
            <a className={`${button.main} ${button.big}`} href="#who">
              {t('enter')}
              <Icon name="forward" />
            </a>
          </div>
          <div className={styles.wall} role="img" aria-label={t('wall')} />
        </section>
        <section id="pieces" className={styles.pieces}>
          <h2>{t('parts.pieces')}</h2>
          <ul>
            {PIECES.map(({ is, icon, tone }) => (
              <li key={is}>
                <Star icon={icon} tone={tone} size={88} />
                <div>
                  <h3>{t(`piece.${is}.name`)}</h3>
                  <p>{t(`piece.${is}.does`)}</p>
                </div>
              </li>
            ))}
          </ul>
        </section>
        <section id="who" className={styles.who}>
          <div className={styles.people}>
            <h2>{t('who.title')}</h2>
            <p>{t(preview ? 'who.preview' : 'who.demo')}</p>
            {!preview && (
              <p>
                {t('who.password')} <strong dir="ltr">{VISITOR_PASSWORD}</strong>
              </p>
            )}
            <ul>
              {(preview ? PREVIEW_LOGINS : VISITOR_LOGINS).map(({ username, is, icon, tone }) => (
                <li key={username}>
                  {/* A plain link: the login leaves this app, which Next.js can't do within a page. */}
                  <a href={`/login?${new URLSearchParams({ as: username, returnTo: back })}`}>
                    <Star icon={icon} tone={tone} size={64} />
                    <span>
                      <strong>{t(`who.${is}.name`)}</strong>
                      <span>{t(`who.${is}.does`)}</span>
                      {!preview && (
                        <span>
                          {t('who.login')} <bdi>{username}</bdi>
                        </span>
                      )}
                    </span>
                    <Icon name="forward" size={24} />
                  </a>
                </li>
              ))}
            </ul>
            {!preview && (
              <>
                <p>{t('who.bothSides')}</p>
                <p>{t('who.othersRead')}</p>
              </>
            )}
          </div>
          <div className={styles.pattern} />
        </section>
      </main>
    </>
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
