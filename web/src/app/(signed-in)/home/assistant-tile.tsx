'use client';

import { type ReactNode, useActionState } from 'react';
import { ProblemNote } from '@/components/problem-note';
import { openRoom } from '../chat/actions';

/** The conversation with the assistant has an address only once it was opened, so this is a button and not a link. */
export function AssistantTile({ className, children }: Readonly<{ className: string | undefined; children: ReactNode }>) {
  const [problem, open, busy] = useActionState(() => openRoom({ assistant: true }), null);
  return (
    <form action={open}>
      <button className={className} type="submit" disabled={busy}>
        {children}
      </button>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}
