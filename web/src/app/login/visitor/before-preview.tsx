'use client';

import { useEffect, useRef, useState } from 'react';
import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import { LanguageSwitch } from '@/components/language-switch';
import styles from './before-preview.module.css';

const DAY = 24 * 60 * 60;

/** Says once that this isn't the real system, and how to see that one. */
export function BeforePreview({ contactUrl, phones }: Readonly<{ contactUrl: string; phones: string[] }>) {
  const t = useTranslations('start.before');
  const dialog = useRef<HTMLDialogElement>(null);
  const [open, setOpen] = useState(true);

  useEffect(() => {
    if (open && !dialog.current?.open) {
      dialog.current?.showModal();
      // Or the first language would have the ring around it, and look like the chosen one
      dialog.current?.focus();
    }
  }, [open]);

  const understood = () => {
    document.cookie = `preview-understood=1; path=/; max-age=${DAY}; samesite=lax`;
    dialog.current?.close();
    setOpen(false);
  };

  return (
    // Escape would close it without an answer
    <dialog
      ref={dialog}
      className={styles.dialog}
      tabIndex={-1}
      aria-labelledby="before-preview"
      onCancel={(event) => event.preventDefault()}
    >
      {/* Those of the page can't be reached behind this, and not everybody reads the first language */}
      <LanguageSwitch />
      <h2 id="before-preview">{t('title')}</h2>
      <p>{t('what')}</p>
      <p>{t('try')}</p>
      {(contactUrl || phones.length > 0) && <p>{t('ask')}</p>}
      {phones.length > 0 && (
        <p className={styles.phones}>
          {phones.map((phone) => (
            <a key={phone} dir="ltr" href={`tel:${phone.replaceAll(' ', '')}`}>
              {phone}
            </a>
          ))}
        </p>
      )}
      <div className={styles.answers}>
        <button className={`${button.main} ${button.big}`} type="button" onClick={understood}>
          {t('understood')}
        </button>
        {contactUrl && (
          <a className={`${button.quiet} ${button.big}`} href={contactUrl}>
            {t('contact')}
          </a>
        )}
      </div>
    </dialog>
  );
}
