// @vitest-environment jsdom
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import { goLive } from '@/lib/live';
import { act, render, screen } from '../../../test/react';
import { dangerousIn } from './lab-alert-action';
import { LabAlerts } from './lab-alerts';

vi.mock('./chat/actions', () => ({ ticket: vi.fn() }));
vi.mock('./lab-alert-action', () => ({ dangerousIn: vi.fn() }));
vi.mock('@/lib/live', () => ({ goLive: vi.fn() }));

let wishes: Parameters<typeof goLive>[0];
const close = vi.fn();
const POTASSIUM = {
  patientName: 'Pat Jones',
  values: [{ id: 'v1', name: 'Potassium', measured: '6.8 mmol/L', meaning: 'far above normal' }],
};

const arrives = (labOrderId: string) =>
  act(async () => wishes.listen['/user/queue/alerts']?.({ id: 'a1', labOrderId, patientId: 'x1' }));

beforeEach(() => {
  close.mockReset();
  vi.mocked(dangerousIn).mockReset().mockResolvedValue(POTASSIUM);
  vi.mocked(goLive).mockImplementation((given) => {
    wishes = given;
    return { send: () => true, close };
  });
});

it('shows whose result is dangerous and leads to the report', async () => {
  render(<LabAlerts address="ws://localhost/ws/chat" />);
  expect(screen.getByRole('alert')).toBeEmptyDOMElement();

  await arrives('o1');

  expect(screen.getByRole('heading', { name: 'Dangerous lab result: Pat Jones' })).toBeInTheDocument();
  expect(screen.getByRole('alert')).toHaveTextContent('Potassium 6.8 mmol/L, far above normal');
  expect(screen.getByRole('link', { name: 'Open the result' })).toHaveAttribute('href', '/results/o1');
});

it.each([
  ['answers nothing', () => Promise.resolve(null)],
  ['fails', () => Promise.reject(new Error('offline'))],
])('shows the alert even when the look-up %s', async (_, lookUp) => {
  vi.mocked(dangerousIn).mockImplementation(lookUp);
  render(<LabAlerts address="ws://localhost/ws/chat" />);

  await arrives('o1');

  expect(screen.getByRole('heading', { name: 'Dangerous lab result' })).toBeInTheDocument();
  expect(screen.getByRole('link', { name: 'Open the result' })).toBeInTheDocument();
});

it('shows the same report once, and hides it when it was seen', async () => {
  render(<LabAlerts address="ws://localhost/ws/chat" />);
  await arrives('o1');
  await arrives('o2');
  await arrives('o1');
  expect(screen.getAllByRole('heading')).toHaveLength(2);

  await userEvent.click(screen.getAllByRole('button', { name: 'I have seen it' })[0] as HTMLElement);

  expect(screen.getByRole('link', { name: 'Open the result' })).toHaveAttribute('href', '/results/o2');
});

it('says that nothing arrives any more when the login has ended', async () => {
  render(<LabAlerts address="ws://localhost/ws/chat" />);
  await act(async () => wishes.onState('elsewhere'));
  expect(screen.getByRole('alert')).toBeEmptyDOMElement();

  await act(async () => wishes.onState('logged-out'));

  expect(screen.getByRole('alert')).toHaveTextContent('Your login has ended');
});

it('closes the connection when it goes away', () => {
  render(<LabAlerts address="ws://localhost/ws/chat" />).unmount();

  expect(close).toHaveBeenCalled();
});
