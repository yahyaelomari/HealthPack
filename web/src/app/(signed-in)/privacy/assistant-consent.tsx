'use client';

import { useActionState } from 'react';
import button from '@/components/button.module.css';
import { ProblemNote } from '@/components/problem-note';
import { decideAboutAssistant } from './actions';
import styles from './privacy.module.css';

/** Says what is true now, and offers the other choice. `since` is null when the patient never decided. */
export function AssistantConsent({ granted, since }: Readonly<{ granted: boolean; since: string | null }>) {
  const [problem, decide, busy] = useActionState(decideAboutAssistant, null);
  return (
    <section className={styles.card} aria-labelledby="assistant">
      <h2 id="assistant">The AI assistant</h2>
      <p>
        You can ask it about your lab reports and other documents, and it shows where in a document each answer comes
        from. It is a computer program and can be wrong. It doesn’t replace your practitioner.
      </p>
      <h3>If you allow it</h3>
      <ul>
        <li>It reads the documents the clinic keeps for you, and nobody else’s.</li>
        <li>
          The text of your documents and your questions are sent to the companies that run the AI, Anthropic and Voyage
          AI. A program first takes out your name, date of birth and contact details. It finds nearly all of them, but
          it can miss one.
        </li>
        <li>Anthropic keeps what it was sent for up to 30 days, to find misuse. Nobody can take that back earlier.</li>
        <li>
          You can change your mind at any time. The assistant then stops at once and deletes everything it had read and
          noted. Your documents stay, and so does your conversation with it in the chat. Only you can open that.
        </li>
      </ul>
      <form className={styles.decision} action={decide}>
        <p role="status" className={granted ? styles.allowed : styles.notAllowed}>
          {stateOf(granted, since)}
        </p>
        <button
          className={granted ? button.danger : button.main}
          type="submit"
          name="decision"
          value={granted ? 'withdraw' : 'allow'}
          disabled={busy}
        >
          {granted ? 'Stop allowing it' : 'Allow the assistant'}
        </button>
      </form>
      {problem && <ProblemNote problem={problem} />}
    </section>
  );
}

function stateOf(granted: boolean, since: string | null): string {
  if (granted) {
    return `Allowed since ${since}`;
  }
  return since ? `Not allowed since ${since}` : 'Not allowed. It can’t read anything of yours.';
}
