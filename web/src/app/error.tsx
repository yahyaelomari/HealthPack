'use client';

import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import { Notice } from '@/components/notice';

/** For bugs. What a service refuses is shown in its place on the page, not here. */
export default function UnexpectedError({ error, retry }: Readonly<{ error: Error & { digest?: string }; retry: () => void }>) {
  const t = useTranslations();
  return (
    <Notice title={t('start.broken.title')} picture="fallen">
      <p>{t('start.broken.text')}</p>
      <button className={`${button.main} ${button.big}`} type="button" onClick={retry}>
        {t('start.broken.again')}
      </button>
      {error.digest && (
        <small>
          {t('problem.reference')} <code dir="ltr">{error.digest}</code>
        </small>
      )}
    </Notice>
  );
}
