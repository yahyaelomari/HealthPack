'use client';

import { useEffect, useRef, useState } from 'react';
import button from '@/components/button.module.css';
import styles from './before-preview.module.css';

const DAY = 24 * 60 * 60;

/** Says once that this isn't the real system, and how to see that one. */
export function BeforePreview({ contactUrl, phones }: Readonly<{ contactUrl: string; phones: string[] }>) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [open, setOpen] = useState(true);

  useEffect(() => {
    if (open && !dialog.current?.open) {
      dialog.current?.showModal();
    }
  }, [open]);

  const understood = () => {
    document.cookie = `preview-understood=1; path=/; max-age=${DAY}; samesite=lax`;
    dialog.current?.close();
    setOpen(false);
  };

  return (
    // Escape would close it without an answer
    <dialog ref={dialog} className={styles.dialog} aria-labelledby="before-preview" onCancel={(event) => event.preventDefault()}>
      <h2 id="before-preview">You’re about to see a preview</h2>
      <p>
        The real HealthPack back end is switched off right now, so this is only the front end with simulated data. Nothing
        you do here is saved.
      </p>
      {(contactUrl || phones.length > 0) && (
        <p>
          Would you like to try the real system? {contactUrl && <a href={contactUrl}>Contact me</a>}
          {contactUrl ? ' and I’ll switch it on' : 'I’ll switch it on'}
          {phones.length > 0 && ', or call '}
          {phones.map((phone, index) => (
            <span key={phone}>
              {index > 0 && ' or '}
              <a className={styles.phone} href={`tel:${phone.replaceAll(' ', '')}`}>
                {phone}
              </a>
            </span>
          ))}
          .
        </p>
      )}
      <button className={button.main} type="button" onClick={understood}>
        I understand, open the preview
      </button>
    </dialog>
  );
}
