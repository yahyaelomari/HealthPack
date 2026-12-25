// @vitest-environment jsdom
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { InvoiceLines } from '@/components/invoice-lines';
import { render, renderPage, screen, within } from '../../../../../test/react';
import { addLine, issue, markVoid, removeLine } from '../actions';
import { AddLine, Issue, MarkVoid, RemoveLine } from './invoice-forms';

vi.mock('../actions', () => ({ addLine: vi.fn(), issue: vi.fn(), markVoid: vi.fn(), removeLine: vi.fn() }));

const euros = (cents: number) => ({ cents, currency: 'EUR' });
const invoice = {
  lines: [
    { id: 'l1', code: 'VISIT-AMB', description: 'Visit', quantity: 1, unitPrice: euros(6000), total: euros(6000) },
    { id: 'l2', code: 'LAB', description: 'Blood test', quantity: 2, unitPrice: euros(1250), total: euros(2500) },
  ],
  total: euros(8500),
  covered: euros(0),
};
const refused = { status: 409, detail: 'It was issued already', correlationId: null };

beforeEach(() => {
  [addLine, issue, markVoid, removeLine].forEach((action) => vi.mocked(action).mockReset().mockResolvedValue(null));
});

describe('the lines of an invoice', () => {
  it('add up to the total', async () => {
    await renderPage(<InvoiceLines invoice={invoice} />);

    expect(screen.getByRole('row', { name: 'Blood test 2 × €12.50 €25.00' })).toBeInTheDocument();
    expect(screen.getByRole('row', { name: 'Total €85.00' })).toBeInTheDocument();
    expect(screen.queryByRole('columnheader', { name: 'Change' })).not.toBeInTheDocument();
  });

  it('show what an insurer pays, and what is left', async () => {
    await renderPage(<InvoiceLines invoice={{ ...invoice, covered: euros(6000) }} />);

    expect(screen.getByRole('row', { name: 'Paid by an insurer €60.00' })).toBeInTheDocument();
    expect(screen.getByRole('row', { name: 'Patient’s share €25.00' })).toBeInTheDocument();
  });

  it('can be removed one by one', async () => {
    await renderPage(
      <InvoiceLines
        invoice={invoice}
        actionFor={(line) => <RemoveLine id="i1" lineId={line.id} about={line.description} />}
      />,
    );

    await userEvent.click(screen.getByRole('button', { name: 'Remove: Blood test' }));

    expect(vi.mocked(removeLine).mock.calls[0]?.slice(0, 2)).toEqual(['i1', 'l2']);
  });
});

describe('checking a draft', () => {
  it('adds something from the price list', async () => {
    render(
      <AddLine
        id="i1"
        prices={[{ code: 'LAB', description: 'Blood test', unitPrice: euros(1250), visitType: null }]}
      />,
    );
    const list = screen.getByRole('combobox', { name: 'What was done' });
    expect(within(list).getByRole('option')).toHaveTextContent('Blood test, €12.50');

    await userEvent.click(screen.getByRole('button', { name: 'Add it' }));

    const sent = vi.mocked(addLine).mock.calls[0]?.[2];
    expect([sent?.get('code'), sent?.get('quantity')]).toEqual(['LAB', '1']);
  });

  it('says why it could not be issued', async () => {
    vi.mocked(issue).mockResolvedValue(refused);
    render(<Issue id="i1" />);

    await userEvent.click(screen.getByRole('button', { name: 'Issue the invoice' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('It was issued already');
  });

  it('needs a reason to make it void', async () => {
    render(<MarkVoid id="i1" />);
    await userEvent.click(screen.getByText('Make this invoice void'));

    await userEvent.click(screen.getByRole('button', { name: 'Make it void' }));
    expect(markVoid).not.toHaveBeenCalled();

    await userEvent.type(screen.getByLabelText('Why does nobody have to pay it?'), 'Charged twice');
    await userEvent.click(screen.getByRole('button', { name: 'Make it void' }));
    expect(vi.mocked(markVoid).mock.calls[0]?.[2].get('reason')).toBe('Charged twice');
  });

  it('says it in other words for a draft, which nobody has got yet', () => {
    render(<MarkVoid id="i1" isDraft />);

    expect(screen.getByText('Nobody has to pay this')).toBeInTheDocument();
  });
});
