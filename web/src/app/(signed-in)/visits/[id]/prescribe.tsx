'use client';

import { type FormEvent, useState, useTransition } from 'react';
import button from '@/components/button.module.css';
import { ConceptPicker } from '@/components/concept-picker';
import { ProblemNote } from '@/components/problem-note';
import { useLoaded } from '@/components/use-loaded';
import { type Interaction, prescribe, type PrescribeAnswer } from '../actions';
import styles from './visit.module.css';

/**
 * A drug that must not be taken with another one of the patient isn't saved. The practitioner sees why, and can only go
 * on with a reason, which the pharmacist reads too. The reason counts for the drugs that were on the page: when a
 * colleague prescribes another one meanwhile, the page asks again.
 */
export function Prescribe({ id }: Readonly<{ id: string }>) {
  const [answer, setAnswer] = useState<PrescribeAnswer | null>(null);
  const [asked, setAsked] = useState<string[]>([]);
  const [round, setRound] = useState(0);
  const [busy, start] = useTransition();
  const loaded = useLoaded();

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    start(async () => {
      const next = await prescribe(id, form);
      setAnswer(next);
      setAsked(form.getAll('overrideDrugs').map(String));
      if (next.prescribed !== null) {
        setRound((before) => before + 1);
      }
    });
  };
  // The danger was about the drug that was chosen then
  const forget = () => setAnswer((before) => (before?.prescribed === null ? null : before));

  const refused = answer?.prescribed === null ? answer : null;
  const dangerous = refused !== null && refused.interactions.length > 0;
  const others = new Map(
    refused?.interactions
      .filter(({ severity }) => severity === 'CONTRAINDICATED')
      .map(({ otherDrug }) => [otherDrug.code, otherDrug.display]),
  );
  const codes = [...others.keys()];
  const added = asked.length > 0 ? codes.filter((code) => !asked.includes(code)) : [];
  return (
    <>
      <div role="status">
        {answer && answer.prescribed !== null && (
          <div className={answer.warnings.length > 0 ? styles.warning : undefined}>
            <p>Prescribed: {answer.prescribed}</p>
            {answer.warnings.length > 0 && <Interactions title="Keep an eye on this" found={answer.warnings} />}
          </div>
        )}
      </div>
      <form key={round} className={styles.form} onSubmit={onSubmit}>
        <div className={styles.fields}>
          <ConceptPicker kind="DRUG" label="Drug" onChoose={forget} />
          <label className={styles.wide}>
            How to take it
            <input name="dosage" maxLength={500} placeholder="1 tablet each morning" required />
          </label>
          <label>
            Quantity
            <input name="quantity" type="number" min={1} max={1000} defaultValue={30} required />
          </label>
          <label>
            Lasts for days
            <input name="daysSupply" type="number" min={1} max={365} defaultValue={30} required />
          </label>
          <label>
            Refills
            <input name="refills" type="number" min={0} max={12} defaultValue={0} required />
          </label>
        </div>
        {refused && !dangerous && <ProblemNote problem={refused.problem} />}
        {refused && dangerous && (
          // With other drugs it is another question, so the old reason doesn't stay as its answer
          <div key={codes.join(' ')} className={styles.danger} role="alert">
            <Interactions title="Not prescribed: these must not be taken together" found={refused.interactions} />
            {added.length > 0 && (
              <p>
                Your reason didn’t cover {added.map((code) => others.get(code)).join(' and ')}. Please write one for all of
                them.
              </p>
            )}
            {codes.map((code) => (
              <input key={code} type="hidden" name="overrideDrugs" value={code} />
            ))}
            <label>
              Why is it needed anyway? The pharmacist reads this.
              <textarea name="overrideReason" rows={2} maxLength={500} required />
            </label>
          </div>
        )}
        <button className={dangerous ? button.danger : button.quiet} type="submit" disabled={busy || !loaded}>
          {dangerous ? 'Prescribe it in spite of the danger' : 'Prescribe'}
        </button>
      </form>
    </>
  );
}

function Interactions({ title, found }: Readonly<{ title: string; found: Interaction[] }>) {
  return (
    <>
      <h3>{title}</h3>
      <ul>
        {found.map(({ drug, otherDrug, effect }) => (
          <li key={`${drug.code} ${otherDrug.code}`}>
            <strong>
              {drug.display} and {otherDrug.display}
            </strong>
            : {effect}
          </li>
        ))}
      </ul>
    </>
  );
}
