'use client';

import Link from 'next/link';
import { useEffect, useState } from 'react';
import button from '@/components/button.module.css';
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
  // Always there, because screen readers only announce what changes inside
  return (
    <div role="alert" className={styles.alerts}>
      {loggedOut && (
        <p className={styles.alert}>
          Your login has ended, so dangerous lab results don’t show up here. Load the page again to log in.
        </p>
      )}
      {alerts.map(({ labOrderId, dangerous }) => (
        <section key={labOrderId} className={styles.alert}>
          <div>
            <h2>Dangerous lab result{dangerous?.patientName && `: ${dangerous.patientName}`}</h2>
            {dangerous?.values.map(({ id, inWords }) => (
              <p key={id}>{inWords}</p>
            ))}
          </div>
          <div className={styles.steps}>
            <Link className={button.danger} href={`/results/${labOrderId}`}>
              Open the report
            </Link>
            <button className={button.quiet} type="button" onClick={() => seen(labOrderId)}>
              I have seen it
            </button>
          </div>
        </section>
      ))}
    </div>
  );
}
