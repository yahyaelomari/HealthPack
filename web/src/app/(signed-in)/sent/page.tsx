import Link from 'next/link';
import type { ReactNode } from 'react';
import button from '@/components/button.module.css';
import { Card } from '@/components/card';
import fields from '@/components/fields.module.css';
import type { IconName } from '@/components/icon';
import { Item, Items } from '@/components/items';
import { PageHead } from '@/components/page-head';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import { Star, type Tone } from '@/components/star';
import table from '@/components/table.module.css';
import { Tabs } from '@/components/tabs';
import type { Problem } from '@/lib/answer';
import { clock } from '@/lib/clock';
import { pageNumber } from '@/lib/pages';
import {
  failedOf,
  hrefOf,
  type Job,
  JOB_STATES,
  jobsIn,
  type Message,
  MESSAGE_STATES,
  messagesIn,
  type Sought,
  soughtIn,
} from '@/lib/sent';
import { allWords, titled } from '@/lib/words';
import styles from './sent.module.css';

export const generateMetadata = () => titled('sent');

interface Look {
  icon: IconName;
  tone: Tone;
}

const MESSAGE: Record<Message['status'], Look> = {
  PENDING: { icon: 'forward', tone: 'saffron' },
  SENT: { icon: 'check', tone: 'emerald' },
  FAILED: { icon: 'attention', tone: 'red' },
  EXPIRED: { icon: 'clock', tone: 'pale' },
  SUPPRESSED: { icon: 'cross', tone: 'pale' },
};
/** For the night to be over, or for the next try. */
const WAITS: Look = { icon: 'moon', tone: 'cobalt' };

const DOCUMENT: Record<Job['status'], Look> = {
  PENDING: { icon: 'clock', tone: 'saffron' },
  COMPLETE: { icon: 'check', tone: 'emerald' },
  FAILED: { icon: 'attention', tone: 'red' },
};

/** What the system sent and made by itself, and what became of it. For an administrator. */
export default async function SentOut({ searchParams }: PageProps<'/sent'>) {
  const [params, t] = await Promise.all([searchParams, allWords()]);
  const sought = soughtIn(params);
  const number = pageNumber(params.page);
  // Whoever just opens the page hears of what failed, even when it is older than the first twenty
  const isStart = sought.status === undefined && number === 0;
  const [list, failed] = await Promise.all([listOf(sought, number), isStart ? failedOf(sought.what) : null]);
  return (
    <>
      <PageHead title={t('titles.sent')} about={t('office.sent.about')} />
      <Tabs
        label={t('office.sent.kinds')}
        tabs={[
          { href: hrefOf({ what: 'messages' }), label: t('office.sent.messages') },
          { href: hrefOf({ what: 'documents' }), label: t('office.sent.documents') },
        ]}
        current={hrefOf({ what: sought.what })}
      />
      {failed?.ok && failed.data > 0 && (
        <Card tight>
          <Items>
            <Item
              shade="red"
              lead={<Star icon="attention" tone="red" size={56} />}
              title={t(`office.sent.failed.${sought.what}`, { count: failed.data })}
              about={t(`office.sent.failed.${sought.what}Text`)}
            >
              <Link className={button.danger} href={hrefOf({ what: sought.what, status: 'FAILED' })}>
                {t('office.sent.failed.show')}
              </Link>
            </Item>
          </Items>
        </Card>
      )}
      <Filter sought={sought} />
      {list.problem && <ProblemNote problem={list.problem} />}
      {list.rows?.length === 0 && (
        <Card>
          <p>{t(sought.status ? 'office.sent.none' : 'office.sent.empty')}</p>
        </Card>
      )}
      {list.rows && list.rows.length > 0 && <Rows rows={list.rows} />}
      {list.rows && (
        <Pager page={list.page} totalPages={list.totalPages} hrefFor={(page) => hrefOf(sought, page)} />
      )}
    </>
  );
}

/** A plain form: what it looks for is in the address, so it can be kept or passed on. */
async function Filter({ sought }: Readonly<{ sought: Sought }>) {
  const t = await allWords();
  const states =
    sought.what === 'documents'
      ? JOB_STATES.map((one) => ({ value: one, label: t(`office.sent.filter.documents.${one}`) }))
      : MESSAGE_STATES.map((one) => ({ value: one, label: t(`office.sent.filter.messages.${one}`) }));
  return (
    // Another kind has other states, and its list begins with every one of them again
    <form key={sought.what} className={fields.form} action="/sent">
      {sought.what === 'documents' && <input type="hidden" name="what" value="documents" />}
      <div className={styles.filter}>
        <label className={fields.field}>
          {t('office.sent.state')}
          <select name="status" defaultValue={sought.status ?? ''}>
            <option value="">{t('office.sent.everyState')}</option>
            {states.map(({ value, label }) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </label>
        <button className={button.main} type="submit">
          {t('office.sent.show')}
        </button>
      </div>
    </form>
  );
}

interface Row {
  id: string;
  createdAt: string;
  what: string;
  whom: ReactNode;
  look: Look;
  state: string;
}

type List =
  | { rows: Row[]; page: number; totalPages: number; problem?: undefined }
  | { rows?: undefined; problem: Problem };

const listOf = (sought: Sought, page: number): Promise<List> =>
  sought.what === 'documents' ? documentRows(sought.status, page) : messageRows(sought.status, page);

async function messageRows(status: Message['status'] | undefined, page: number): Promise<List> {
  const [answer, t, times] = await Promise.all([messagesIn(status, page), allWords(), clock()]);
  if (!answer.ok) {
    return { problem: answer.problem };
  }
  const now = Date.now();
  const { content, page: shown } = answer.data;
  return {
    page: shown.number,
    totalPages: shown.totalPages,
    rows: content.map((one) => {
      const waits = one.status === 'PENDING' && Date.parse(one.nextAttemptAt) > now;
      const until = { day: times.day(one.nextAttemptAt), time: times.time(one.nextAttemptAt) };
      const home = one.recipientType === 'PATIENT' ? 'patients' : 'practitioners';
      return {
        id: one.id,
        createdAt: one.createdAt,
        what: t(`office.sent.template.${one.template}`),
        whom: <Link href={`/${home}/${one.recipientId}`}>{t(`office.sent.${one.recipientType}`)}</Link>,
        look: waits ? WAITS : MESSAGE[one.status],
        state: waits
          ? t('office.sent.message.waits', { when: t('common.at', until) })
          : t(`office.sent.message.${one.status}`),
      };
    }),
  };
}

async function documentRows(status: Job['status'] | undefined, page: number): Promise<List> {
  const [answer, t] = await Promise.all([jobsIn(status, page), allWords()]);
  if (!answer.ok) {
    return { problem: answer.problem };
  }
  const { content, page: shown } = answer.data;
  return {
    page: shown.number,
    totalPages: shown.totalPages,
    rows: content.map(({ id, createdAt, type, patientId, status: state, attempts }) => ({
      id,
      createdAt,
      what: t(`documentType.${type}`),
      whom: <Link href={`/patients/${patientId}`}>{t('office.sent.PATIENT')}</Link>,
      look: DOCUMENT[state],
      state:
        state === 'PENDING' && attempts > 0
          ? t('office.sent.document.again', { count: attempts })
          : t(`office.sent.document.${state}`, { count: attempts }),
    })),
  };
}

async function Rows({ rows }: Readonly<{ rows: Row[] }>) {
  const [t, times] = await Promise.all([allWords(), clock()]);
  return (
    <div className={table.scroll}>
      <table className={`${table.table} ${styles.list}`}>
        <thead>
          <tr>
            <th scope="col">{t('office.sent.when')}</th>
            <th scope="col">{t('office.sent.what')}</th>
            <th scope="col">{t('office.sent.whom')}</th>
            <th scope="col">{t('office.sent.state')}</th>
          </tr>
        </thead>
        <tbody>
          {rows.map(({ id, createdAt, what, whom, look, state }) => (
            <tr key={id}>
              <td className={styles.when}>
                <time dateTime={createdAt}>
                  {t('office.sent.at', { date: times.dateOnly(times.isoDay(createdAt)), time: times.time(createdAt) })}
                </time>
              </td>
              <th scope="row">{what}</th>
              <td>{whom}</td>
              <td>
                <span className={styles.state} data-tone={look.tone}>
                  <Star {...look} size={32} />
                  {state}
                </span>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
