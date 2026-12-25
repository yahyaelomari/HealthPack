'use client';

import { useRouter } from 'next/navigation';
import { type FormEvent, useEffect, useRef, useState, useTransition } from 'react';
import { useTranslations } from 'use-intl';
import { hold, release } from '@/app/(signed-in)/book/actions';
import type { Problem } from '@/lib/answer';
import button from './button.module.css';
import { Countdown } from './countdown';
import { ProblemNote } from './problem-note';
import styles from './slot-picker.module.css';

export interface DaySlots {
  /** "Thu 24 Dec" */
  name: string;
  slots: { start: string; end: string; time: string }[];
}

type Slot = DaySlots['slots'][number];

interface Props {
  practitionerId: string;
  practitionerName: string;
  days: DaySlots[];
  /** Books or moves. It comes back with a problem or not at all: when it works, it leads to another page. */
  finish: (
    practitionerId: string,
    slot: { start: string; end: string },
    form: FormData,
  ) => Promise<Problem | undefined>;
  finishLabel: string;
  asksForReason: boolean;
}

/** The free times of a week. A picked one is kept for this person while they confirm. */
export function SlotPicker({ practitionerId, practitionerName, days, finish, finishLabel, asksForReason }: Props) {
  const t = useTranslations();
  const router = useRouter();
  const [busy, startWork] = useTransition();
  const [kept, setKept] = useState<{ slot: Slot; day: string; expiresAt: string } | null>(null);
  const [problem, setProblem] = useState<Problem | null>(null);
  const dialog = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    if (kept) {
      dialog.current?.showModal();
    } else {
      dialog.current?.close();
    }
  }, [kept]);

  function pick(slot: Slot, day: string) {
    setProblem(null);
    startWork(async () => {
      const answer = await hold(practitionerId, { start: slot.start, end: slot.end });
      if (answer.ok) {
        setKept({ slot, day, expiresAt: answer.data.expiresAt });
      } else {
        lost(answer.problem);
      }
    });
  }

  /** Someone else was faster, or the time ran out: say so and show what is free now. */
  function lost(why: Problem) {
    setKept(null);
    setProblem(why);
    router.refresh();
  }

  function letGo() {
    if (kept) {
      const { start, end } = kept.slot;
      startWork(() => release(practitionerId, { start, end }));
    }
    setKept(null);
  }

  function confirm(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!kept) {
      return;
    }
    const { start, end } = kept.slot;
    const form = new FormData(event.currentTarget);
    setProblem(null);
    startWork(async () => {
      const why = await finish(practitionerId, { start, end }, form);
      if (why?.status === 409) {
        lost(why);
      } else {
        setProblem(why ?? null);
      }
    });
  }

  return (
    <>
      {problem && !kept && <ProblemNote problem={problem} />}
      <div className={styles.week}>
        {days.map(({ name, slots }) => (
          <section key={name} className={styles.day}>
            <h3>{name}</h3>
            {slots.length === 0 ? (
              <p className={styles.none}>{t('picker.nothing')}</p>
            ) : (
              <ul>
                {slots.map((slot) => (
                  <li key={slot.start}>
                    <button
                      type="button"
                      disabled={busy}
                      aria-label={t('common.at', { day: name, time: slot.time })}
                      onClick={() => pick(slot, name)}
                    >
                      {slot.time}
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </section>
        ))}
      </div>
      <dialog
        ref={dialog}
        className={styles.dialog}
        aria-labelledby="confirm-title"
        onCancel={(event) => {
          event.preventDefault();
          letGo();
        }}
      >
        {kept && (
          <form className={styles.form} onSubmit={confirm}>
            <h2 id="confirm-title">
              {t('common.at', { day: kept.day, time: kept.slot.time })}
            </h2>
            <p>{t('picker.with', { name: practitionerName })}</p>
            <Countdown
              until={kept.expiresAt}
              onEnd={() => lost({ status: 409, detail: t('problems.keptTooLong'), correlationId: null })}
            />
            {asksForReason && (
              <label className={styles.field}>
                {t('picker.about')} <span>{t('picker.optional')}</span>
                <textarea name="reason" rows={3} maxLength={500} dir="auto" />
              </label>
            )}
            {problem && <ProblemNote problem={problem} />}
            <div className={styles.actions}>
              <button className={button.main} type="submit" disabled={busy}>
                {finishLabel}
              </button>
              <button className={button.quiet} type="button" disabled={busy} onClick={letGo}>
                {t('picker.other')}
              </button>
            </div>
          </form>
        )}
      </dialog>
    </>
  );
}
