import Link from 'next/link';
import button from '@/components/button.module.css';
import { Icon } from '@/components/icon';
import { PageHead } from '@/components/page-head';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import { NameStar, toneOf } from '@/components/star';
import table from '@/components/table.module.css';
import { answerTo, scheduling } from '@/lib/gateway';
import { pageNumber } from '@/lib/pages';
import { allWords, titled } from '@/lib/words';
import styles from './practitioners.module.css';

export const generateMetadata = () => titled('practitioners');

export default async function Practitioners({ searchParams }: PageProps<'/practitioners'>) {
  const [{ page }, t] = await Promise.all([searchParams, allWords()]);
  const answer = await answerTo(
    scheduling().GET('/api/v1/practitioners', {
      params: { query: { page: pageNumber(page), size: 20, sort: ['fullName', 'id'] } },
    }),
  );
  return (
    <>
      <PageHead title={t('titles.practitioners')}>
        <Link className={button.main} href="/practitioners/new">
          <Icon name="plus" />
          {t('titles.practitionerNew')}
        </Link>
      </PageHead>
      {!answer.ok && <ProblemNote problem={answer.problem} />}
      {answer.ok && answer.data.content.length === 0 && <p>{t('office.practitioners.none')}</p>}
      {answer.ok && answer.data.content.length > 0 && (
        <div className={table.scroll}>
          <table className={`${table.table} ${styles.list}`}>
            <thead>
              <tr>
                <th scope="col">{t('office.practitioner.name')}</th>
                <th scope="col">{t('office.practitioner.specialty')}</th>
                <th scope="col">{t('office.practitioner.npi')}</th>
                <td />
              </tr>
            </thead>
            <tbody>
              {answer.data.content.map(({ id, fullName, specialty, npi }) => (
                <tr key={id}>
                  <th scope="row">
                    <span className={styles.who}>
                      <NameStar name={fullName} tone={toneOf(id)} size={48} />
                      <bdi>{fullName}</bdi>
                    </span>
                  </th>
                  <td>{t(`specialty.${specialty}`)}</td>
                  <td>
                    <bdi dir="ltr">{npi}</bdi>
                  </td>
                  <td>
                    <Link
                      className={button.quiet}
                      href={`/practitioners/${id}`}
                      aria-label={t('office.practitioners.openFor', { name: fullName })}
                    >
                      {t('office.patients.open')}
                    </Link>
                  </td>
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
