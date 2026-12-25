import type { ReactNode } from 'react';
import type { Invoice, InvoiceLine } from '@/lib/invoices';
import { amounts } from '@/lib/clock';
import type { Money } from '@/lib/money';
import { named } from '@/lib/terms';
import { allWords } from '@/lib/words';
import styles from './invoice-lines.module.css';
import table from './table.module.css';

/** What an invoice charges for. `actionFor` adds a column with what can be done with a line. */
export async function InvoiceLines({
  invoice: { lines, total, covered },
  actionFor,
}: Readonly<{ invoice: Pick<Invoice, 'lines' | 'total' | 'covered'>; actionFor?: (line: InvoiceLine) => ReactNode }>) {
  const [t, inWords] = await Promise.all([allWords(), amounts()]);
  const sums: [string, Money][] = [[t('invoice.total'), total]];
  if (covered.cents > 0) {
    sums.push(
      [t('invoice.covered'), covered],
      [t('invoice.share'), { ...total, cents: total.cents - covered.cents }],
    );
  }
  return (
    <div className={table.scroll}>
      <table className={`${table.table} ${styles.lines}`}>
        <thead>
          <tr>
            <th scope="col">{t('invoice.what')}</th>
            <th className={table.number} scope="col">
              {t('invoice.price')}
            </th>
            <th className={table.number} scope="col">
              {t('invoice.amount')}
            </th>
            {actionFor && <th scope="col">{t('invoice.change')}</th>}
          </tr>
        </thead>
        <tbody>
          {lines.map((line) => (
            <tr key={line.id}>
              <th scope="row">{named(line.description, (term) => t(`terms.${term}`))}</th>
              <td className={table.number}>
                {line.quantity > 1 && `${line.quantity} × `}
                {inWords(line.unitPrice)}
              </td>
              <td className={table.number}>{inWords(line.total)}</td>
              {actionFor && <td>{actionFor(line)}</td>}
            </tr>
          ))}
        </tbody>
        <tfoot>
          {sums.map(([name, amount]) => (
            <tr key={name}>
              <th scope="row" colSpan={2}>
                {name}
              </th>
              <td className={table.number}>{inWords(amount)}</td>
              {actionFor && <td />}
            </tr>
          ))}
        </tfoot>
      </table>
    </div>
  );
}
