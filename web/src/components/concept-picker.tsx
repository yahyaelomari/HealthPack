'use client';

import { type KeyboardEvent, useEffect, useId, useRef, useState } from 'react';
import { useTranslations } from 'use-intl';
import type { Answer } from '@/lib/answer';
import { type Concept, type ConceptKind, findConcepts } from '@/lib/concepts';
import styles from './concept-picker.module.css';
import { ProblemNote } from './problem-note';

/** As in terminology-service, which finds nothing for less. */
const SHORTEST = 3;
const TYPING_PAUSE = 250;

/**
 * Finds something in the official lists by its name. Only what was chosen from the list counts, because the services
 * take codes and not words. The code is sent as `code`.
 */
export function ConceptPicker({
  kind,
  label,
  onChoose,
}: Readonly<{ kind: ConceptKind; label: string; onChoose?: (concept: Concept) => void }>) {
  const t = useTranslations('concepts');
  const id = useId();
  const input = useRef<HTMLInputElement>(null);
  const [text, setText] = useState('');
  const [chosen, setChosen] = useState<Concept | null>(null);
  const [found, setFound] = useState<Answer<Concept[]> | null>(null);
  const [at, setAt] = useState(-1);
  const list = found?.ok ? found.data : [];

  useEffect(() => {
    input.current?.setCustomValidity(chosen ? '' : t('choose'));
  }, [chosen, t]);

  useEffect(() => {
    if (chosen || text.trim().length < SHORTEST) {
      return undefined;
    }
    let outdated = false;
    const timer = setTimeout(async () => {
      const answer = await findConcepts(kind, text.trim());
      if (!outdated) {
        setFound(answer);
        setAt(-1);
      }
    }, TYPING_PAUSE);
    return () => {
      outdated = true;
      clearTimeout(timer);
    };
  }, [chosen, kind, text]);

  const choose = (concept: Concept) => {
    setChosen(concept);
    setText(concept.display);
    setFound(null);
    onChoose?.(concept);
  };
  const type = (typed: string) => {
    setText(typed);
    setChosen(null);
    if (typed.trim().length < SHORTEST) {
      setFound(null);
    }
  };
  const press = (event: KeyboardEvent) => {
    const marked = list[at];
    if (event.key === 'ArrowDown' && list.length > 0) {
      event.preventDefault();
      setAt((at + 1) % list.length);
    } else if (event.key === 'ArrowUp' && list.length > 0) {
      event.preventDefault();
      setAt(at <= 0 ? list.length - 1 : at - 1);
    } else if (event.key === 'Enter' && marked) {
      event.preventDefault();
      choose(marked);
    } else if (event.key === 'Escape') {
      setFound(null);
    }
  };

  return (
    <div className={styles.picker}>
      <label htmlFor={id}>{label}</label>
      <input
        ref={input}
        id={id}
        type="text"
        role="combobox"
        autoComplete="off"
        placeholder={t('placeholder')}
        dir="auto"
        maxLength={100}
        aria-autocomplete="list"
        aria-expanded={list.length > 0}
        aria-controls={`${id}-list`}
        aria-activedescendant={at >= 0 ? `${id}-${at}` : undefined}
        value={text}
        onChange={(event) => type(event.target.value)}
        onKeyDown={press}
        onBlur={() => setFound(null)}
      />
      <input type="hidden" name="code" value={chosen?.code ?? ''} />
      {/* The official lists are in English, whatever the page is in */}
      <ul id={`${id}-list`} role="listbox" aria-label={label} hidden={list.length === 0} lang="en" dir="ltr">
        {list.map((concept, position) => (
          <li
            key={concept.code}
            id={`${id}-${position}`}
            role="option"
            aria-selected={position === at}
            // The field keeps the focus, or it would close the list before the click arrives
            onMouseDown={(event) => event.preventDefault()}
            onClick={() => choose(concept)}
          >
            {concept.display}
          </li>
        ))}
      </ul>
      <p className={styles.count} role="status">
        {found?.ok && (list.length === 0 ? t('nothing') : t('found', { count: list.length }))}
      </p>
      {found && !found.ok && <ProblemNote problem={found.problem} />}
    </div>
  );
}
