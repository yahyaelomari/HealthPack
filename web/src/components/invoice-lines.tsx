import type { ReactNode } from 'react';
import type { Invoice, InvoiceLine } from '@/lib/invoices';
import { inWords } from '@/lib/money';
import styles from './invoice-lines.module.css';
import table from './table.module.css';

/** What an invoice charges for. `actionFor` adds a column with what can be done with a line. */
export function InvoiceLines({
  invoice: { lines, total },
  actionFor,
}: Readonly<{ invoice: Pick<Invoice, 'lines' | 'total'>; actionFor?: (line: InvoiceLine) => ReactNode }>) {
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
          <tr>
            <th scope="row" colSpan={2}>
              Total
            </th>
            <td>{inWords(total)}</td>
            {actionFor && <td />}
          </tr>
        </tfoot>
      </table>
    </div>
  );
}
