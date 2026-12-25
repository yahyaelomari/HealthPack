'use client';

import { type FormEvent, type ReactNode, useEffect, useRef, useState, useTransition } from 'react';
import { useLocale, useTranslations } from 'use-intl';
import button from '@/components/button.module.css';
import { ConceptPicker } from '@/components/concept-picker';
import fields from '@/components/fields.module.css';
import { ProblemNote } from '@/components/problem-note';
import { Star } from '@/components/star';
import { useLoaded } from '@/components/use-loaded';
import { type Interaction, prescribe, type PrescribeAnswer } from '../actions';
import styles from './visit.module.css';

/** The names of drugs are English in every language. */
const drug = (chunks: ReactNode) => <bdi>{chunks}</bdi>;

/**
 * A drug that must not be taken with another one of the patient isn't saved. The practitioner sees why, and can only go
 * on with a reason, which the pharmacist reads too. The reason counts for the drugs that were on the page: when a
 * colleague prescribes another one meanwhile, the page asks again.
 */
export function Prescribe({ id }: Readonly<{ id: string }>) {
  const t = useTranslations('doctor');
  const locale = useLocale();
  const [answer, setAnswer] = useState<PrescribeAnswer | null>(null);
  const [asked, setAsked] = useState<string[]>([]);
  const [round, setRound] = useState(0);
  const [stopped, setStopped] = useState(false);
  const [busy, start] = useTransition();
  const loaded = useLoaded();
  const warning = useRef<HTMLDivElement>(null);
  const said = useRef<HTMLDivElement>(null);

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    start(async () => {
      const next = await prescribe(id, form);
      setAnswer(next);
      setAsked(form.getAll('overrideDrugs').map(String));
      setStopped(false);
      if (next.prescribed !== null) {
        setRound((before) => before + 1);
      }
    });
  };
  // The danger was about the drug that was chosen then
  const forget = () => setAnswer((before) => (before?.prescribed === null ? null : before));
  const stop = () => {
    setAnswer(null);
    setAsked([]);
    setStopped(true);
    setRound((before) => before + 1);
    said.current?.focus();
  };
  const refused = answer?.prescribed === null ? answer : null;
  const dangerous = refused !== null && refused.interactions.length > 0;
  const others = new Map(
    refused?.interactions
      .filter(({ severity }) => severity === 'CONTRAINDICATED')
      .map(({ otherDrug }) => [otherDrug.code, otherDrug.display]),
  );
  const codes = [...others.keys()];
  const added = asked.length > 0 ? codes.filter((code) => !asked.includes(code)) : [];

  // The button that was pressed may be far below the warning on a phone
  useEffect(() => {
    if (dangerous) {
      warning.current?.scrollIntoView?.({ block: 'start' });
      warning.current?.focus({ preventScroll: true });
    }
  }, [dangerous, answer]);

  return (
    <>
      <div ref={said} role="status" tabIndex={-1} className={styles.said}>
        {stopped && <p>{t('danger.stopped')}</p>}
        {answer && answer.prescribed !== null && (
          <>
            <p>{t.rich('drug.done', { name: answer.prescribed, drug })}</p>
            {answer.warnings.length > 0 && (
              <div className={styles.warning}>
                <h3>{t('danger.watch')}</h3>
                <Interactions found={answer.warnings} />
              </div>
            )}
          </>
        )}
      </div>
      <form key={round} className={styles.form} onSubmit={onSubmit}>
        {refused && dangerous && (
          // With other drugs it is another question, so the old reason doesn't stay as its answer
          <div key={codes.join(' ')} ref={warning} className={styles.danger} role="alert" tabIndex={-1}>
            <Star icon="alert" tone="red" size={92} />
            <div>
              <h3>{t('danger.title')}</h3>
              <Interactions found={refused.interactions} />
              {added.length > 0 && (
                <p>
                  <strong>
                    {t.rich('danger.missing', {
                      drugs: new Intl.ListFormat(locale).format(added.map((code) => others.get(code) ?? code)),
                      drug,
                    })}
                  </strong>
                </p>
              )}
              {codes.map((code) => (
                <input key={code} type="hidden" name="overrideDrugs" value={code} />
              ))}
              <label className={fields.field}>
                {t('danger.why')}
                <textarea name="overrideReason" rows={2} maxLength={500} dir="auto" required />
              </label>
              <div className={styles.steps}>
                {/* What is on its way can't be called back, and the page mustn't say that nothing was prescribed */}
                <button className={`${button.main} ${button.big}`} type="button" disabled={busy} onClick={stop}>
                  {t('danger.stop')}
                </button>
                <button className={`${button.danger} ${button.big}`} type="submit" disabled={busy || !loaded}>
                  {t('danger.anyway')}
                </button>
              </div>
            </div>
          </div>
        )}
        <ConceptPicker kind="DRUG" label={t('drug.what')} onChoose={forget} />
        <label className={fields.field}>
          {t('drug.how')}
          <input name="dosage" maxLength={500} placeholder={t('drug.example')} dir="auto" required />
        </label>
        <div className={fields.row}>
          <div className={fields.fields}>
            <label>
              {t('drug.quantity')}
              <input name="quantity" type="number" min={1} max={1000} defaultValue={30} required />
            </label>
            <label>
              {t('drug.days')}
              <input name="daysSupply" type="number" min={1} max={365} defaultValue={30} required />
            </label>
            <label>
              {t('drug.refills')}
              <input name="refills" type="number" min={0} max={12} defaultValue={0} required />
            </label>
          </div>
          {!dangerous && (
            <button className={button.main} type="submit" disabled={busy || !loaded}>
              {t('drug.add')}
            </button>
          )}
        </div>
        {refused && !dangerous && <ProblemNote problem={refused.problem} />}
      </form>
    </>
  );
}

/** Which drugs don't go together, the worst first, as pharmacy-service found them. What can happen is in English there. */
function Interactions({ found }: Readonly<{ found: Interaction[] }>) {
  const t = useTranslations('doctor.danger');
  return (
    <ul className={styles.interactions}>
      {found.map(({ drug: one, otherDrug: other, severity, effect }) => (
        <li key={`${one.code} ${other.code}`}>
          <strong>{t.rich('pair', { one: one.ingredient, other: other.ingredient, drug })}</strong>
          <p>
            <bdi lang="en">{effect}</bdi> {t(`rated.${severity}`)}
          </p>
          <div className={styles.pair}>
            <span>
              <Star icon="pill" tone="saffron" size={48} />
              <bdi>{other.display}</bdi>
            </span>
            <svg className={styles.cross} width="64" height="30" viewBox="0 0 64 30" aria-hidden="true">
              <path d="M0 15h20M44 15h20M24 5l16 20M40 5 24 25" />
            </svg>
            <span>
              <Star icon="pill" tone="red" size={48} />
              <bdi>{one.display}</bdi>
            </span>
          </div>
        </li>
      ))}
    </ul>
  );
}
