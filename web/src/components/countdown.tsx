'use client';

import { useEffect, useEffectEvent, useState } from 'react';

const SECOND = 1000;

/** How long something is still kept. Tells once when that is over. */
export function Countdown({ until, onEnd }: Readonly<{ until: string; onEnd: () => void }>) {
  const [left, setLeft] = useState(() => secondsUntil(until));
  const ended = useEffectEvent(onEnd);

  useEffect(() => {
    const timer = setInterval(() => {
      const seconds = secondsUntil(until);
      setLeft(seconds);
      if (seconds === 0) {
        clearInterval(timer);
        ended();
      }
    }, SECOND);
    return () => clearInterval(timer);
  }, [until]);

  // role="timer" is not read out every second
  return (
    <p role="timer">
      Kept for you for {Math.floor(left / 60)}:{String(left % 60).padStart(2, '0')}
    </p>
  );
}

function secondsUntil(instant: string): number {
  return Math.max(0, Math.ceil((Date.parse(instant) - Date.now()) / SECOND));
}
