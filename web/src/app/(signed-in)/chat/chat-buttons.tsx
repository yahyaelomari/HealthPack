'use client';

import { useActionState } from 'react';
import button from '@/components/button.module.css';
import { ProblemNote } from '@/components/problem-note';
import { closeRoom, openRoom } from './actions';

/** Opens the conversation with somebody, also when there is one already. */
export function WriteTo({
  whom,
  label,
  about,
}: Readonly<{ whom: Parameters<typeof openRoom>[0]; label: string; about?: string }>) {
  const [problem, open, busy] = useActionState(() => openRoom(whom), null);
  return (
    <form action={open}>
      <button className={button.quiet} type="submit" disabled={busy} aria-label={about}>
        {label}
      </button>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}

export function CloseRoom({ id }: Readonly<{ id: string }>) {
  const [problem, close, busy] = useActionState(() => closeRoom(id), null);
  return (
    <form action={close}>
      <button className={button.quiet} type="submit" disabled={busy}>
        End this conversation
      </button>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}
