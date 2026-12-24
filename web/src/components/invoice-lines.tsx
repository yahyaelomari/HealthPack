import type { ReactNode } from 'react';
import type { Invoice, InvoiceLine } from '@/lib/invoices';
import { inWords, type Money } from '@/lib/money';
import styles from './invoice-lines.module.css';
import table from './table.module.css';

/** What an invoice charges for. `actionFor` adds a column with what can be done with a line. */
export function InvoiceLines({
  invoice: { lines, total, covered },
  actionFor,
}: Readonly<{ invoice: Pick<Invoice, 'lines' | 'total' | 'covered'>; actionFor?: (line: InvoiceLine) => ReactNode }>) {
  const sums: [string, Money][] = [['Total', total]];
  if (covered.cents > 0) {
    sums.push(['Paid by an insurer', covered], ['Patient’s share', { ...total, cents: total.cents - covered.cents }]);
  }
  return (
    <div className={table.scroll}>
      <table className={`${table.table} ${styles.lines}`}>
        <thead>
          <tr>
            <th scope="col">What</th>
            <th scope="col">Price</th>
            <th scope="col">Amount</th>
            {actionFor && <th scope="col">Change</th>}
          </tr>
        </thead>
        <tbody>
          {lines.map((line) => (
            <tr key={line.id}>
              <th scope="row">{line.description}</th>
              <td>
                {line.quantity > 1 && `${line.quantity} × `}
                {inWords(line.unitPrice)}
              </td>
              <td>{inWords(line.total)}</td>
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
              <td>{inWords(amount)}</td>
              {actionFor && <td />}
            </tr>
          ))}
        </tfoot>
      </table>
    </div>
  );
}
