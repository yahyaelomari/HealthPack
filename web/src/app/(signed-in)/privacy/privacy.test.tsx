// @vitest-environment jsdom
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { decideAboutAssistant } from './actions';
import { AssistantConsent } from './assistant-consent';

vi.mock('./actions', () => ({ decideAboutAssistant: vi.fn() }));

const decisionSent = () => vi.mocked(decideAboutAssistant).mock.calls[0]?.[1].get('decision');

beforeEach(() => {
  vi.mocked(decideAboutAssistant).mockReset().mockResolvedValue(null);
});

describe('the decision about the assistant', () => {
  it('starts as a no, and can become a yes', async () => {
    render(<AssistantConsent granted={false} since={null} />);
    expect(screen.getByRole('status')).toHaveTextContent('Not allowed. It can’t read anything of yours.');

    await userEvent.click(screen.getByRole('button', { name: 'Allow the assistant' }));

    expect(decisionSent()).toBe('allow');
  });

  it('says since when it is a yes, and can be taken back', async () => {
    render(<AssistantConsent granted since="Monday 21 December, 9:30" />);
    expect(screen.getByRole('status')).toHaveTextContent('Allowed since Monday 21 December, 9:30');

    await userEvent.click(screen.getByRole('button', { name: 'Stop allowing it' }));

    expect(decisionSent()).toBe('withdraw');
  });

  it('says since when it is a no again', () => {
    render(<AssistantConsent granted={false} since="Tuesday 22 December, 18:00" />);
    expect(screen.getByRole('status')).toHaveTextContent('Not allowed since Tuesday 22 December, 18:00');
  });

  it('tells the patient when it could not be saved', async () => {
    const problem = { status: 503, detail: 'Please try again', correlationId: null };
    vi.mocked(decideAboutAssistant).mockResolvedValue(problem);
    render(<AssistantConsent granted since="Monday 21 December, 9:30" />);

    await userEvent.click(screen.getByRole('button', { name: 'Stop allowing it' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Please try again');
    expect(screen.getByRole('status')).toHaveTextContent('Allowed since');
  });

  it('says plainly what leaves the clinic', () => {
    render(<AssistantConsent granted={false} since={null} />);
    expect(screen.getByText(/are sent to the companies that run the AI/)).toHaveTextContent('it can miss one');
    expect(screen.getByText(/keeps what it was sent for up to 30 days/)).toBeInTheDocument();
    expect(screen.getByText(/You can change your mind/)).toHaveTextContent('so does your conversation');
  });
});
