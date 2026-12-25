import { Columns } from '@/components/card';
import { PageHead } from '@/components/page-head';
import { ProblemNote } from '@/components/problem-note';
import { NameStar, toneOf } from '@/components/star';
import { practitioner } from '@/lib/appointments';
import { answerTo, scheduling } from '@/lib/gateway';
import { allWords, titled } from '@/lib/words';
import { LoginCard } from '../../login-card';
import { HoursForm } from '../hours-form';
import { ContactForm } from '../practitioner-forms';

export const generateMetadata = () => titled('practitioner');

/** When a practitioner works, where messages reach them, and which login is theirs. */
export default async function PractitionerDetails({ params, searchParams }: PageProps<'/practitioners/[id]'>) {
  const [{ id }, query, t] = await Promise.all([params, searchParams, allWords()]);
  const [who, hours, contact] = await Promise.all([
    practitioner(id),
    answerTo(
      scheduling().GET('/api/v1/practitioners/{practitionerId}/availability', {
        params: { path: { practitionerId: id } },
      }),
    ),
    answerTo(scheduling().GET('/api/v1/practitioners/{id}/contact', { params: { path: { id } } })),
  ]);
  const back = { href: '/practitioners', label: t('titles.practitioners') };
  if (!who.ok) {
    return (
      <>
        <PageHead title={t('titles.practitioner')} back={back} />
        <ProblemNote problem={who.problem} />
      </>
    );
  }
  const { fullName, specialty, npi } = who.data;
  const about = { specialty: t(`specialty.${specialty}`), npi };
  return (
    <>
      <PageHead
        title={fullName}
        about={
          query.new === undefined ? t('office.practitioner.about', about) : t('office.practitioner.registered', about)
        }
        back={back}
        lead={<NameStar name={fullName} tone={toneOf(id)} size={104} />}
      />
      <Columns
        main={hours.ok ? <HoursForm id={id} hours={hours.data} /> : <ProblemNote problem={hours.problem} />}
        aside={
          <>
            {contact.ok ? <ContactForm id={id} contact={contact.data} /> : <ProblemNote problem={contact.problem} />}
            <LoginCard type="PRACTITIONER" targetId={id} />
          </>
        }
      />
    </>
  );
}
