import type { Metadata } from 'next';
import { NotLinked } from '@/components/not-linked';
import { ProblemNote } from '@/components/problem-note';
import { SettingsTabs } from '@/components/tabs';
import { answerTo, notifications } from '@/lib/gateway';
import { me } from '@/lib/me';
import { BrowserMessages } from './browser-messages';
import { PreferencesForm } from './preferences-form';

export const metadata: Metadata = { title: 'Messages from the clinic' };

export default async function Messages() {
  const who = await me();
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  const { patientId } = who.data;
  if (!patientId) {
    return <NotLinked roles={who.data.roles} />;
  }
  const answer = await answerTo(
    notifications().GET('/api/v1/notifications/preferences/{patientId}', { params: { path: { patientId } } }),
  );
  return (
    <>
      <SettingsTabs current="/messages" />
      <h1>Messages from the clinic</h1>
      <p>We write to you when an appointment is booked, moved or cancelled, and the day before it.</p>
      {answer.ok ? <PreferencesForm preferences={answer.data} /> : <ProblemNote problem={answer.problem} />}
      <BrowserMessages />
    </>
  );
}
