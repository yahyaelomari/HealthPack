'use client';

import Link from 'next/link';
import { type ReactNode, useEffect, useState } from 'react';
import { useTranslations } from 'use-intl';
import { Icon } from '@/components/icon';
import { goLive } from '@/lib/live';
import { ticket } from './chat/actions';
import { type Dangerous, dangerousIn } from './lab-alert-action';
import styles from './lab-alerts.module.css';

interface Alert {
  labOrderId: string;
  dangerous: Dangerous | null;
}

/**
 * Shows a dangerous lab result on whatever page the practitioner has open. The email from notification-service is the
 * message that has to arrive; this one is only faster.
 */
export function LabAlerts({ address }: Readonly<{ address: string }>) {
  const t = useTranslations('doctor.alert');
  const [alerts, setAlerts] = useState<Alert[]>([]);
  const [loggedOut, setLoggedOut] = useState(false);

  useEffect(() => {
    const put = (alert: Alert) =>
      setAlerts((before) => [alert, ...before.filter(({ labOrderId }) => labOrderId !== alert.labOrderId)]);
    const connection = goLive({
      address,
      ticket,
      listen: {
        '/user/queue/alerts': (frame) => {
          const { labOrderId } = frame as { labOrderId: string };
          // Shown at once, and the details follow. Without them it still leads to the report
          put({ labOrderId, dangerous: null });
          dangerousIn(labOrderId).then(
            (dangerous) =>
              setAlerts((before) => before.map((one) => (one.labOrderId === labOrderId ? { ...one, dangerous } : one))),
            () => undefined,
          );
        },
      },
      onState: (state) => setLoggedOut(state === 'logged-out'),
    });
    return () => connection.close();
  }, [address]);

  const seen = (id: string) => setAlerts((before) => before.filter(({ labOrderId }) => labOrderId !== id));
  const who = (chunks: ReactNode) => <bdi>{chunks}</bdi>;
  // Always there, because screen readers only announce what changes inside
  return (
    <div role="alert">
      {loggedOut && (
        <div className={styles.alert}>
          <Icon name="alert" size={30} />
          <p className={styles.words}>{t('loggedOut')}</p>
        </div>
      )}
      {alerts.map(({ labOrderId, dangerous }) => (
        <section key={labOrderId} className={styles.alert}>
          <Icon name="alert" size={30} />
          <div className={styles.words}>
            <h2>{dangerous?.patientName ? t.rich('titleFor', { name: dangerous.patientName, who }) : t('title')}</h2>
            {dangerous?.values.map(({ id, name, measured, meaning }) => (
              <p key={id}>
                {t.rich('value', { name, value: measured, meaning, ltr: (chunks) => <bdi dir="ltr">{chunks}</bdi> })}
              </p>
            ))}
          </div>
          <div className={styles.steps}>
            <Link className={styles.open} href={`/results/${labOrderId}`}>
              {t('open')}
            </Link>
            <button className={styles.seen} type="button" onClick={() => seen(labOrderId)}>
              {t('seen')}
            </button>
          </div>
        </section>
      ))}
    </div>
  );
}
