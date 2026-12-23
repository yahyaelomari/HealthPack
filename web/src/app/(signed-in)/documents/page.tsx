import type { Metadata } from 'next';
import button from '@/components/button.module.css';
import { NotLinked } from '@/components/not-linked';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import { documentName, documentsOf } from '@/lib/documents';
import { me } from '@/lib/me';
import { pageNumber } from '@/lib/pages';
import { settings } from '@/lib/settings';
import { clinicTimes } from '@/lib/times';
import styles from './page.module.css';

export const metadata: Metadata = { title: 'Your documents' };

export default async function Documents({ searchParams }: PageProps<'/documents'>) {
  const [who, { page, problem }] = await Promise.all([me(), searchParams]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  if (!who.data.patientId) {
    return <NotLinked roles={who.data.roles} />;
  }
  const answer = await documentsOf(who.data.patientId, pageNumber(page));
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { documents, page: shown, totalPages } = answer.data;
  const times = clinicTimes(settings().clinicTimeZone);
  return (
    <>
      <h1>Your documents</h1>
      {problem !== undefined && (
        <ProblemNote
          problem={{
            status: 503,
            detail: 'The file could not be opened. Please try again in a moment.',
            correlationId: null,
          }}
        />
      )}
      {documents.length === 0 ? (
        <p>There is nothing here yet. The clinic’s confirmation of an appointment will be the first one.</p>
      ) : (
        <ul className={styles.list}>
          {documents.map(({ id, type, createdAt, signed }) => (
            <li key={id}>
              <div>
                <h2>{documentName(type)}</h2>
                <p>
                  From {times.day(createdAt)}
                  {signed && ', signed by the clinic'}
                </p>
              </div>
              {/* A plain link: the answer is a file, not a page of this app */}
              <a className={button.quiet} href={`/documents/${id}/file`}>
                Download the PDF
              </a>
            </li>
          ))}
        </ul>
      )}
      <Pager page={shown} totalPages={totalPages} hrefFor={(number) => `/documents?page=${number}`} />
    </>
  );
}
