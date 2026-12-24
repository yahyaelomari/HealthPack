'use client';

import { useRouter } from 'next/navigation';
import { useEffect, useState } from 'react';

const PARTS: Record<string, string> = {
  APPOINTMENTS: 'appointments',
  TIMELINE: 'what happened',
  LAB_VALUES: 'lab values',
  PRESCRIPTIONS: 'drugs',
};

/** A lab report changes many things at once. They are read together. */
const PAUSE = 400;

/** When the browser has given up, because it got an error instead of a stream. */
const TRY_AGAIN_AFTER = 30_000;

/** Reads the page again when something in the record changes, and says what it was. */
export function LiveRecord({ patientId }: Readonly<{ patientId: string }>) {
  const router = useRouter();
  const [changed, setChanged] = useState<string[]>([]);

  useEffect(() => {
    let changes: EventSource | null = null;
    let reading: ReturnType<typeof setTimeout> | undefined;
    let connecting: ReturnType<typeof setTimeout> | undefined;
    let listenedBefore = false;
    let refused = false;

    const readAgain = () => {
      clearTimeout(reading);
      reading = setTimeout(() => router.refresh(), PAUSE);
    };
    const hangUp = () => {
      clearTimeout(connecting);
      changes?.close();
      changes = null;
    };
    const listen = () => {
      const source = new EventSource(`/records/${patientId}/changes`);
      changes = source;
      source.addEventListener('listening', () => {
        // Nobody knows what happened while the connection was away
        if (listenedBefore) {
          readAgain();
        }
        listenedBefore = true;
      });
      source.addEventListener('changed', ({ data }: MessageEvent<string>) => {
        const part = PARTS[data];
        if (part) {
          setChanged((before) => (before.includes(part) ? before : [...before, part]));
          readAgain();
        }
      });
      source.addEventListener('refused', () => {
        refused = true;
        hangUp();
      });
      // The connection has ended. Most of the time the browser connects again by itself
      source.addEventListener('error', () => {
        if (document.hidden) {
          hangUp(); // a login may have five open, and those are for the pages that somebody looks at
        } else if (source.readyState === EventSource.CLOSED) {
          hangUp();
          connecting = setTimeout(listen, TRY_AGAIN_AFTER);
        }
      });
    };
    const lookedAt = () => {
      if (!document.hidden && !changes && !refused) {
        hangUp();
        listen();
      }
    };

    listen();
    document.addEventListener('visibilitychange', lookedAt);
    return () => {
      document.removeEventListener('visibilitychange', lookedAt);
      clearTimeout(reading);
      hangUp();
    };
  }, [patientId, router]);

  return <p role="status">{changed.length > 0 && `New since you opened this page: ${changed.join(', ')}`}</p>;
}
