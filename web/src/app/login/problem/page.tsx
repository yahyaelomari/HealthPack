import type { Metadata } from 'next';
import { Notice } from '@/components/notice';

export const metadata: Metadata = { title: 'Login problem' };

const REASONS: Record<string, { title: string; text: string }> = {
  unavailable: {
    title: 'Logging in is not possible right now',
    text: 'The login service does not answer. Please try again in a few minutes.',
  },
  expired: {
    title: 'That login took too long',
    text: 'For your safety a login has to be finished within half an hour, in the browser where it began.',
  },
};

const REFUSED = {
  title: 'You are not logged in',
  text: 'The login was stopped, or its answer did not match. Nothing was changed.',
};

export default async function LoginProblem({ searchParams }: PageProps<'/login/problem'>) {
  const { why } = await searchParams;
  const reason = (typeof why === 'string' && Object.hasOwn(REASONS, why) && REASONS[why]) || REFUSED;
  return (
    <Notice title={reason.title}>
      <p>{reason.text}</p>
      <p>
        {/* A plain link: the login leaves this app, which Next.js can't do within a page. */}
        <a href="/login">Log in again</a>
      </p>
    </Notice>
  );
}
