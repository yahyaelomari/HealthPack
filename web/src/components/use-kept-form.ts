import { type FormEvent, useState, useTransition } from 'react';
import type { Problem } from '@/lib/answer';
import { useLoaded } from './use-loaded';

/**
 * A form that keeps what was typed when a service refuses, and starts empty again when it was saved: put `round` on it
 * as its key. React would empty it in both cases.
 */
export function useKeptForm(send: (form: FormData) => Promise<Problem | null>) {
  const [problem, setProblem] = useState<Problem | null>(null);
  const [round, setRound] = useState(0);
  const [sending, start] = useTransition();
  const loaded = useLoaded();
  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    start(async () => {
      const refused = await send(form);
      setProblem(refused);
      if (refused === null) {
        setRound((before) => before + 1);
      }
    });
  };
  return { problem, busy: sending || !loaded, round, onSubmit };
}
