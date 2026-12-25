import Link from 'next/link';
import type { ReactNode } from 'react';
import button from '@/components/button.module.css';
import { Card, Row } from '@/components/card';
import fields from '@/components/fields.module.css';
import { Icon } from '@/components/icon';
import { PageHead } from '@/components/page-head';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import { Star } from '@/components/star';
import { type AuditEntry, entriesFor, hrefOf, lastCheck, type Wanted, wantedIn } from '@/lib/audit';
import { FACTS, factInWords, isFact } from '@/lib/audit-words';
import { clock } from '@/lib/clock';
import { me } from '@/lib/me';
import { pageNumber } from '@/lib/pages';
import { ownProblem } from '@/lib/problems';
import { allWords, titled } from '@/lib/words';
import styles from './audit.module.css';
import { ChainState } from './chain-state';
import { lookOf } from './entry-look';

export const generateMetadata = () => titled('audit');

/** Who changed what, for an administrator. The log itself can only grow. */
export default async function AuditLog({ searchParams }: PageProps<'/audit'>) {
  const [params, times, t] = await Promise.all([searchParams, clock(), allWords()]);
  const wanted = wantedIn(params);
  const [who, check, answer] = await Promise.all([
    me(),
    lastCheck(),
    entriesFor(wanted, pageNumber(params.page), times),
  ]);
  const title = t('titles.audit');
  if (!answer.ok) {
    return (
      <>
        <PageHead title={title} />
        <ProblemNote problem={answer.problem} />
      </>
    );
  }
  const { entries, about, page, totalPages } = answer.data;
  const own = who.ok ? who.data.subject : null;
  const at = (instant: string) => t('common.at', { day: times.day(instant), time: times.time(instant) });
  return (
    <>
      <PageHead title={title} about={t('office.audit.about')} />
      {check.ok ? (
        <ChainState check={check.data && { ...check.data, when: at(check.data.checkedAt) }} />
      ) : (
        <ProblemNote problem={check.problem} />
      )}
      {params.problem !== undefined && <ProblemNote problem={await ownProblem(503, 'fileNotMade')} />}
      <Filter wanted={wanted} />
      {wanted.patient && (
        <Row>
          <strong>
            {about === null
              ? t('office.audit.onePatient')
              : t.rich('office.audit.onlyPatient', { who: about, name: (name) => <bdi>{name}</bdi> })}
          </strong>
          <a className={button.quiet} href={`/audit/patients/${wanted.patient}/export`}>
            <Icon name="download" />
            {t('office.audit.download')}
          </a>
          <Link className={button.quiet} href={hrefOf({ ...wanted, patient: undefined })}>
            {t('office.audit.everyPatient')}
          </Link>
        </Row>
      )}
      {wanted.login && (
        <Row>
          <strong>
            {wanted.login === own
              ? t('office.audit.onlyYou')
              : t.rich('office.audit.onlyLogin', { login: shortOf(wanted.login), id })}
          </strong>
          <Link className={button.quiet} href={hrefOf({ ...wanted, login: undefined })}>
            {t('office.audit.everyLogin')}
          </Link>
        </Row>
      )}
      <Card>
        {entries.length === 0 ? (
          <p>{t('office.audit.none')}</p>
        ) : (
          <Chain entries={entries} wanted={wanted} own={own} />
        )}
      </Card>
      <Pager page={page} totalPages={totalPages} hrefFor={(number) => hrefOf(wanted, number)} />
    </>
  );
}

/** A plain form: what it looks for is in the address, so a search can be kept or passed on. */
async function Filter({ wanted }: Readonly<{ wanted: Wanted }>) {
  const t = await allWords();
  return (
    <form className={fields.form} action="/audit">
      {wanted.patient && <input type="hidden" name="patient" value={wanted.patient} />}
      {wanted.login && <input type="hidden" name="login" value={wanted.login} />}
      <div className={styles.filter}>
        <label className={fields.field}>
          {t('office.audit.filter.what')}
          <select name="what" defaultValue={wanted.what ?? ''}>
            <option value="">{t('office.audit.filter.everything')}</option>
            {(Object.keys(FACTS) as (keyof typeof FACTS)[]).map((group) => (
              <optgroup key={group} label={t(`facts.groups.${group}`)}>
                {FACTS[group].map((type) => (
                  <option key={type} value={type}>
                    {factInWords(type, t)}
                  </option>
                ))}
              </optgroup>
            ))}
          </select>
        </label>
        <label className={fields.field}>
          {t('office.audit.filter.from')}
          <input type="date" name="from" defaultValue={wanted.from} />
        </label>
        <label className={fields.field}>
          {t('office.audit.filter.until')}
          <input type="date" name="until" defaultValue={wanted.until} />
        </label>
        <button className={button.main} type="submit">
          {t('office.audit.filter.show')}
        </button>
      </div>
    </form>
  );
}

type Named = AuditEntry & { patientName: string | null };

/** Each entry holds on to the one before it. The line stands for that, so where a filter left some out there is none. */
async function Chain({
  entries,
  wanted,
  own,
}: Readonly<{ entries: Named[]; wanted: Wanted; own: string | null }>) {
  const [t, times] = await Promise.all([allWords(), clock()]);
  return (
    <ol className={styles.chain} aria-label={t('office.audit.entries')}>
      {entries.map(({ position, type, occurredAt, actor, patientId, patientName }, index) => {
        const name = <bdi>{patientName ?? t('common.nameMissing')}</bdi>;
        return (
          <li key={position} data-chained={entries[index + 1]?.position === position - 1}>
            <Star {...lookOf(type)} size={56} />
            <strong>{isFact(type) ? factInWords(type, t) : <code dir="ltr">{type}</code>}</strong>
            <span className={patientId === null ? styles.quiet : undefined}>
              {patientId === null && t('office.audit.noPatient')}
              {patientId !== null &&
                (wanted.patient ? name : <Link href={hrefOf({ ...wanted, patient: patientId })}>{name}</Link>)}
            </span>
            <span>
              {actor === null ? (
                t('office.audit.automatic')
              ) : (
                <Link href={hrefOf({ ...wanted, login: actor })} title={actor}>
                  {actor === own ? t('office.audit.you') : t.rich('office.audit.login', { login: shortOf(actor), id })}
                </Link>
              )}
            </span>
            <time className={styles.quiet} dateTime={occurredAt}>
              {t('office.audit.at', { date: times.dateOnly(times.isoDay(occurredAt)), time: times.time(occurredAt) })}
            </time>
          </li>
        );
      })}
    </ol>
  );
}

/** The log knows logins and no names. Keycloak finds the person with the whole ID. */
const shortOf = (login: string) => login.slice(-8);

/** Digits and letters would change places in Arabic. */
const id = (text: ReactNode) => <bdi dir="ltr">{text}</bdi>;
