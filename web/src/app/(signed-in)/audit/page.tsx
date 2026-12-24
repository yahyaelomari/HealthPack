import type { Metadata } from 'next';
import Link from 'next/link';
import button from '@/components/button.module.css';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import table from '@/components/table.module.css';
import { type AuditEntry, entriesFor, hrefOf, lastCheck, type Wanted, wantedIn } from '@/lib/audit';
import { FACTS, factInWords } from '@/lib/audit-words';
import { me } from '@/lib/me';
import { pageNumber } from '@/lib/pages';
import { settings } from '@/lib/settings';
import { clinicTimes, dateOnly } from '@/lib/times';
import styles from './audit.module.css';
import { ChainState } from './chain-state';

export const metadata: Metadata = { title: 'Audit log' };

/** Who changed what, for an administrator. The log itself can only grow. */
export default async function AuditLog({ searchParams }: PageProps<'/audit'>) {
  const params = await searchParams;
  const wanted = wantedIn(params);
  const times = clinicTimes(settings().clinicTimeZone);
  const [who, check, answer] = await Promise.all([
    me(),
    lastCheck(),
    entriesFor(wanted, pageNumber(params.page), times),
  ]);
  if (!answer.ok) {
    return (
      <>
        <h1>Audit log</h1>
        <ProblemNote problem={answer.problem} />
      </>
    );
  }
  const { entries, about, page, totalPages } = answer.data;
  const own = who.ok ? who.data.subject : null;
  const at = (instant: string) => `${times.day(instant)} at ${times.time(instant)}`;
  return (
    <>
      <h1>Audit log</h1>
      <p className={styles.quiet}>Every change to a record, and who made it. Reading a record isn’t noted.</p>
      {check.ok ? (
        <ChainState check={check.data && { ...check.data, when: at(check.data.checkedAt) }} />
      ) : (
        <ProblemNote problem={check.problem} />
      )}
      {params.problem !== undefined && (
        <ProblemNote
          problem={{ status: 503, detail: 'The file can’t be made right now. Please try again.', correlationId: null }}
        />
      )}
      <Filter wanted={wanted} />
      {wanted.patient && (
        <p className={styles.only}>
          <strong>Only the records of {about ?? 'one patient'}</strong>
          <a href={`/audit/patients/${wanted.patient}/export`}>Download the whole history</a>
          <Link href={hrefOf({ ...wanted, patient: undefined })}>Show every patient</Link>
        </p>
      )}
      {wanted.login && (
        <p className={styles.only}>
          <strong>Only what {loginInWords(wanted.login, own).toLowerCase()} did</strong>
          <Link href={hrefOf({ ...wanted, login: undefined })}>Show every login</Link>
        </p>
      )}
      {entries.length === 0 ? (
        <p>Nothing happened that fits.</p>
      ) : (
        <div className={table.scroll}>
          <table className={table.table}>
            <thead>
              <tr>
                <th scope="col">When</th>
                <th scope="col">What</th>
                <th scope="col">Patient</th>
                <th scope="col">Who</th>
              </tr>
            </thead>
            <tbody>
              {entries.map((one) => (
                <tr key={one.position}>
                  <td className={styles.when}>
                    {dateOnly(times.isoDay(one.occurredAt))}, {times.time(one.occurredAt)}
                  </td>
                  <th scope="row">{factInWords(one.type)}</th>
                  <td>
                    <Patient entry={one} wanted={wanted} />
                  </td>
                  <td>
                    {one.actor === null ? (
                      'Automatic'
                    ) : (
                      <Link href={hrefOf({ ...wanted, login: one.actor })} title={one.actor}>
                        {loginInWords(one.actor, own)}
                      </Link>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <Pager page={page} totalPages={totalPages} hrefFor={(number) => hrefOf(wanted, number)} />
    </>
  );
}

/** A plain form: what it looks for is in the address, so a search can be kept or passed on. */
function Filter({ wanted }: Readonly<{ wanted: Wanted }>) {
  return (
    <form className={styles.form} action="/audit">
      {wanted.patient && <input type="hidden" name="patient" value={wanted.patient} />}
      {wanted.login && <input type="hidden" name="login" value={wanted.login} />}
      <label>
        What
        <select name="what" defaultValue={wanted.what ?? ''}>
          <option value="">Everything</option>
          {Object.entries(FACTS).map(([group, facts]) => (
            <optgroup key={group} label={group}>
              {Object.entries(facts).map(([type, words]) => (
                <option key={type} value={type}>
                  {words}
                </option>
              ))}
            </optgroup>
          ))}
        </select>
      </label>
      <label>
        From
        <input type="date" name="from" defaultValue={wanted.from} />
      </label>
      <label>
        Until
        <input type="date" name="until" defaultValue={wanted.until} />
      </label>
      <button className={button.main} type="submit">
        Show
      </button>
    </form>
  );
}

function Patient({
  entry,
  wanted,
}: Readonly<{ entry: AuditEntry & { patientName: string | null }; wanted: Wanted }>) {
  if (entry.patientId === null) {
    return <span className={styles.quiet}>Not about a patient</span>;
  }
  const name = entry.patientName ?? 'The name can’t be shown right now';
  return wanted.patient ? name : <Link href={hrefOf({ ...wanted, patient: entry.patientId })}>{name}</Link>;
}

/** The log knows logins and no names. Keycloak finds the person with the whole ID. */
function loginInWords(login: string, own: string | null): string {
  return login === own ? 'You' : `Login ${login.slice(-8)}`;
}
