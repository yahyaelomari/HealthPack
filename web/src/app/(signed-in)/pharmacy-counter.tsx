'use client';

import { useRef, useState, useTransition } from 'react';
import button from '@/components/button.module.css';
import { ProblemNote } from '@/components/problem-note';
import type { Answer, Problem } from '@/lib/answer';
import type { PatientSummary } from '@/lib/practice';
import { PatientSearch } from './patient-search';
import { handOut, type OpenPrescription, openPrescriptions } from './pharmacy-actions';
import styles from './pharmacy-counter.module.css';

/** Find the person at the counter, see what is ready for them, hand it out. */
export function PharmacyCounter() {
  const [patient, setPatient] = useState<PatientSummary | null>(null);
  const [found, setFound] = useState<Answer<OpenPrescription[]> | null>(null);
  const [handedOut, setHandedOut] = useState<string | null>(null);
  const [busy, start] = useTransition();
  const load = (chosen: PatientSummary, done: string | null = null) =>
    start(async () => {
      const answer = await openPrescriptions(chosen.id);
      setPatient(chosen);
      setFound(answer);
      setHandedOut(done);
    });
  if (!patient || !found) {
    return (
      <PatientSearch
        actionFor={(one) => (
          <button
            className={button.quiet}
            type="button"
            disabled={busy}
            aria-label={`Open the prescriptions of ${one.fullName}, born ${one.birthDate}`}
            onClick={() => load(one)}
          >
            Prescriptions
          </button>
        )}
      />
    );
  }
  return (
    <>
      <h1>{patient.fullName}</h1>
      <div>
        <p>
          Born {patient.birthDate}, record {patient.mrn}. Ask for the date of birth before you hand anything out.
        </p>
        <p className={styles.done} role="status">
          {handedOut && `Handed out: ${handedOut}`}
        </p>
      </div>
      {!found.ok && <ProblemNote problem={found.problem} />}
      {found.ok && found.data.length === 0 && <p>Nothing is ready for this patient.</p>}
      {found.ok && found.data.length > 0 && (
        <ul className={styles.list}>
          {found.data.map((one) => (
            // A new version is a new prescription to look at: its form starts over, with a new key
            <Ready key={`${one.id} ${one.version}`} prescription={one} onChange={(done) => load(patient, done)} />
          ))}
        </ul>
      )}
      <p>
        <button className={button.quiet} type="button" onClick={() => setPatient(null)}>
          Next patient
        </button>
      </p>
    </>
  );
}

function Ready({
  prescription: { id, version, display, dosage, quantity, daysSupply, refillsLeft, timesDispensed, overrideReason },
  onChange,
}: Readonly<{ prescription: OpenPrescription; onChange: (handedOut: string | null) => void }>) {
  const [problem, setProblem] = useState<Problem | null>(null);
  const [busy, start] = useTransition();
  const key = useRef<string | null>(null);
  const submit = () =>
    start(async () => {
      key.current ??= crypto.randomUUID();
      const refused = await handOut(id, version, key.current);
      setProblem(refused);
      if (!refused) {
        onChange(display);
      }
    });
  return (
    <li>
      <h2>{display}</h2>
      <p>
        <strong>Give {quantity}</strong>, enough for {daysSupply === 1 ? '1 day' : `${daysSupply} days`}: {dosage}
      </p>
      <p className={styles.times}>
        {before(timesDispensed)}, {refillsLeft === 1 ? '1 refill' : `${refillsLeft} refills`} left
      </p>
      {overrideReason && (
        <p className={styles.warning}>
          Prescribed although it must not be taken with another drug of this patient. The practitioner’s reason:{' '}
          {overrideReason}
        </p>
      )}
      {problem && <ProblemNote problem={problem} />}
      {problem?.status === 409 ? (
        <button className={button.quiet} type="button" onClick={() => onChange(null)}>
          Load it again
        </button>
      ) : (
        <button className={button.main} type="button" disabled={busy} aria-label={`Hand out ${display}`} onClick={submit}>
          Hand it out
        </button>
      )}
    </li>
  );
}

function before(times: number): string {
  if (times === 0) {
    return 'The first time';
  }
  return times === 1 ? 'Handed out once before' : `Handed out ${times} times before`;
}
