import type { Metadata } from 'next';
import Link from 'next/link';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import table from '@/components/table.module.css';
import { Tabs } from '@/components/tabs';
import { type InvoiceStatus, invoicesIn, isLate, stateInWords } from '@/lib/invoices';
import { inWords } from '@/lib/money';
import { pageNumber } from '@/lib/pages';
import { settings } from '@/lib/settings';
import { clinicTimes } from '@/lib/times';
import styles from './billing.module.css';

export const metadata: Metadata = { title: 'Billing' };

interface State {
  status: InvoiceStatus;
  label: string;
  none: string;
}

const TO_CHECK: State = {
  status: 'DRAFT',
  label: 'To check',
  none: 'No draft waits. The next finished visit makes one.',
};
const STATES: State[] = [
  TO_CHECK,
  { status: 'ISSUED', label: 'Not paid yet', none: 'Every invoice is paid.' },
  { status: 'PAID', label: 'Paid', none: 'No invoice was paid yet.' },
  { status: 'VOID', label: 'Void', none: 'No invoice was made void.' },
];

const hrefOf = (status: InvoiceStatus) => `/billing?status=${status}`;

export default async function Billing({ searchParams }: PageProps<'/billing'>) {
  const { status, page } = await searchParams;
  const shown = STATES.find((one) => one.status === status) ?? TO_CHECK;
  const answer = await invoicesIn(shown.status, pageNumber(page));
  const times = clinicTimes(settings().clinicTimeZone);
  const today = times.isoDay(new Date());
  return (
    <>
      <h1>Billing</h1>
      <Tabs
        label="Invoices by state"
        tabs={STATES.map(({ status: one, label }) => ({ href: hrefOf(one), label }))}
        current={hrefOf(shown.status)}
      />
      {!answer.ok && <ProblemNote problem={answer.problem} />}
      {answer.ok && answer.data.invoices.length === 0 && <p>{shown.none}</p>}
      {answer.ok && answer.data.invoices.length > 0 && (
        <div className={table.scroll}>
          <table className={table.table}>
            <thead>
              <tr>
                <th scope="col">Invoice</th>
                <th scope="col">Patient</th>
                <th scope="col">Total</th>
                <th scope="col">State</th>
              </tr>
            </thead>
            <tbody>
              {answer.data.invoices.map((one) => (
                <tr key={one.id}>
                  <th scope="row">
                    <Link href={`/billing/${one.id}`}>{one.number ?? `Draft of ${times.day(one.createdAt)}`}</Link>
                  </th>
                  <td>{one.patientName ?? 'The name can’t be shown right now'}</td>
                  <td>{inWords(one.total)}</td>
                  <td className={isLate(one, today) ? styles.late : undefined}>{stateInWords(one, today)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {answer.ok && (
        <Pager
          page={answer.data.page}
          totalPages={answer.data.totalPages}
          hrefFor={(number) => `${hrefOf(shown.status)}&page=${number}`}
        />
      )}
    </>
  );
}
