import type { Metadata } from 'next';
import { ProblemNote } from '@/components/problem-note';
import { practitioner, specialtyName } from '@/lib/appointments';
import { answerTo, scheduling } from '@/lib/gateway';
import { LinkLogin } from '../../link-login';
import { HoursForm } from '../hours-form';
import { ContactForm } from '../practitioner-forms';

export const metadata: Metadata = { title: 'Practitioner' };

/** When a practitioner works, where messages reach them, and which login is theirs. */
export default async function PractitionerDetails({ params, searchParams }: PageProps<'/practitioners/[id]'>) {
  const [{ id }, query] = await Promise.all([params, searchParams]);
  const [who, hours, contact] = await Promise.all([
    practitioner(id),
    answerTo(
      scheduling().GET('/api/v1/practitioners/{practitionerId}/availability', {
        params: { path: { practitionerId: id } },
      }),
    ),
    answerTo(scheduling().GET('/api/v1/practitioners/{id}/contact', { params: { path: { id } } })),
  ]);
  if (!who.ok) {
    return (
      <>
        <h1>Practitioner</h1>
        <ProblemNote problem={who.problem} />
      </>
    );
  }
  const { fullName, specialty, npi } = who.data;
  return (
    <>
      <h1>{fullName}</h1>
      <p>
        {query.new !== undefined && 'Registered. '}
        {specialtyName(specialty)}, registration number {npi}.
      </p>
      {hours.ok ? <HoursForm id={id} hours={hours.data} /> : <ProblemNote problem={hours.problem} />}
      {contact.ok ? <ContactForm id={id} contact={contact.data} /> : <ProblemNote problem={contact.problem} />}
      <LinkLogin type="PRACTITIONER" targetId={id} />
    </>
  );
}
