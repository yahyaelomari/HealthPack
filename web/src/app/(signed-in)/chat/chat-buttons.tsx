'use client';

import { useActionState } from 'react';
import { useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import { ProblemNote } from '@/components/problem-note';
import { closeRoom, openRoom } from './actions';

/** Opens the conversation with somebody, also when there is one already. */
export function WriteTo({
  whom,
  label,
  about,
  look = 'quiet',
}: Readonly<{
  whom: Parameters<typeof openRoom>[0];
  label: string;
  about?: string;
  look?: 'main' | 'quiet' | 'danger';
}>) {
  const [problem, open, busy] = useActionState(() => openRoom(whom), null);
  return (
    <form action={open}>
      <button className={button[look]} type="submit" disabled={busy} aria-label={about}>
        {label}
      </button>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}

export function CloseRoom({ id }: Readonly<{ id: string }>) {
  const t = useTranslations('chat.room');
  const [problem, close, busy] = useActionState(() => closeRoom(id), null);
  return (
    <form action={close}>
      <button className={button.quiet} type="submit" disabled={busy}>
        {t('end')}
      </button>
      {problem && <ProblemNote problem={problem} />}
    </form>
  );
}
