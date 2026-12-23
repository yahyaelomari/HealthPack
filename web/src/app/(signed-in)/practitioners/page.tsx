import type { Metadata } from 'next';
import Link from 'next/link';
import button from '@/components/button.module.css';
import fields from '@/components/fields.module.css';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import table from '@/components/table.module.css';
import { specialtyName } from '@/lib/appointments';
import { answerTo, scheduling } from '@/lib/gateway';
import { pageNumber } from '@/lib/pages';

export const metadata: Metadata = { title: 'Practitioners' };

export default async function Practitioners({ searchParams }: PageProps<'/practitioners'>) {
  const { page } = await searchParams;
  const answer = await answerTo(
    scheduling().GET('/api/v1/practitioners', {
      params: { query: { page: pageNumber(page), size: 20, sort: ['fullName', 'id'] } },
    }),
  );
  return (
    <>
      <div className={fields.head}>
        <h1>Practitioners</h1>
        <Link className={button.main} href="/practitioners/new">
          Register a practitioner
        </Link>
      </div>
      {!answer.ok && <ProblemNote problem={answer.problem} />}
      {answer.ok && answer.data.content.length === 0 && <p>Nobody is registered yet.</p>}
      {answer.ok && answer.data.content.length > 0 && (
        <div className={table.scroll}>
          <table className={table.table}>
            <thead>
              <tr>
                <th scope="col">Name</th>
                <th scope="col">Specialty</th>
                <th scope="col">Registration number</th>
              </tr>
            </thead>
            <tbody>
              {answer.data.content.map(({ id, fullName, specialty, npi }) => (
                <tr key={id}>
                  <th scope="row">
                    <Link href={`/practitioners/${id}`}>{fullName}</Link>
                  </th>
                  <td>{specialtyName(specialty)}</td>
                  <td>{npi}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {answer.ok && (
        <Pager
          page={answer.data.page.number}
          totalPages={answer.data.page.totalPages}
          hrefFor={(number) => `/practitioners?page=${number}`}
        />
      )}
    </>
  );
}
