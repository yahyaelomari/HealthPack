import Link from 'next/link';
import button from '@/components/button.module.css';
import { Columns } from '@/components/card';
import { Icon } from '@/components/icon';
import { PageHead } from '@/components/page-head';
import { ProblemNote } from '@/components/problem-note';
import { NameStar, toneOf } from '@/components/star';
import { answerTo, patients } from '@/lib/gateway';
import { valuesOf } from '@/lib/patient-form';
import { ownProblem } from '@/lib/problems';
import { allWords, titled } from '@/lib/words';
import { LoginCard } from '../../login-card';
import { PatientDetailsForm } from '../patient-form';
import { CloseRecord } from './close-record';

export const generateMetadata = () => titled('patient');

/** Who a patient is and how to reach them. What is medical isn't here: an administrator doesn't see it. */
export default async function PatientDetails({ params, searchParams }: PageProps<'/patients/[id]'>) {
  const [{ id }, query, t] = await Promise.all([params, searchParams, allWords()]);
  const answer = await answerTo(patients().GET('/api/v1/patients/{id}', { params: { path: { id } } }));
  const back = { href: '/patients', label: t('titles.patients') };
  if (!answer.ok) {
    return (
      <>
        <PageHead title={t('titles.patient')} back={back} />
        <ProblemNote problem={answer.problem} />
      </>
    );
  }
  const patient = answer.data;
  const { fullName, mrn, status } = patient;
  const about = { mrn, status: t(`patientStatus.${status}`) };
  return (
    <>
      <PageHead
        title={fullName}
        about={query.new === undefined ? t('office.patient.about', about) : t('office.patient.registered', about)}
        back={back}
        lead={<NameStar name={fullName} tone={toneOf(id)} size={104} />}
      >
        <Link className={button.quiet} href={`/audit?patient=${id}`}>
          <Icon name="shield" />
          {t('office.patients.happened')}
        </Link>
        <a className={button.quiet} href={`/patients/${id}/fhir`}>
          <Icon name="download" />
          {t('office.patient.fhir')}
        </a>
      </PageHead>
      {query.problem !== undefined && <ProblemNote problem={await ownProblem(503, 'fileNotMade')} />}
      <Columns
        main={<PatientDetailsForm id={id} version={patient.version} values={valuesOf(patient)} />}
        aside={
          <>
            <LoginCard type="PATIENT" targetId={id} />
            {(status === 'ACTIVE' || status === 'INACTIVE') && <CloseRecord id={id} active={status === 'ACTIVE'} />}
          </>
        }
      />
    </>
  );
}
