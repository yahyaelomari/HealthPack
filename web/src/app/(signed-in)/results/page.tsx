import Link from 'next/link';
import button from '@/components/button.module.css';
import { Card } from '@/components/card';
import type { IconName } from '@/components/icon';
import { Item, Items } from '@/components/items';
import { NotLinked } from '@/components/not-linked';
import { PageHead } from '@/components/page-head';
import { Pager } from '@/components/pager';
import { ProblemNote } from '@/components/problem-note';
import { Star, type Tone } from '@/components/star';
import { RecordTabs } from '@/components/tabs';
import { clock } from '@/lib/clock';
import { type LabOrder, labOrdersOf } from '@/lib/lab';
import { me } from '@/lib/me';
import { pageNumber } from '@/lib/pages';
import { named } from '@/lib/terms';
import { allWords, titled } from '@/lib/words';

export const generateMetadata = () => titled('results');

const LOOK: Record<LabOrder['status'], { icon: IconName; tone: Tone; edge?: Tone }> = {
  ORDERED: { icon: 'clock', tone: 'white', edge: 'cobalt' },
  RESULTED: { icon: 'flask', tone: 'emerald' },
  CANCELLED: { icon: 'cross', tone: 'white', edge: 'pale' },
};

export default async function LabResults({ searchParams }: PageProps<'/results'>) {
  const [who, { page }] = await Promise.all([me(), searchParams]);
  if (!who.ok) {
    return <ProblemNote problem={who.problem} />;
  }
  if (!who.data.patientId) {
    return <NotLinked roles={who.data.roles} />;
  }
  const [answer, t, times] = await Promise.all([
    labOrdersOf(who.data.patientId, pageNumber(page)),
    allWords(),
    clock(),
  ]);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { orders, page: shown, totalPages } = answer.data;
  return (
    <>
      <PageHead title={t('patient.record.title')} />
      <RecordTabs current="/results" />
      {orders.length === 0 ? (
        <Card>
          <p>{t('patient.results.none')}</p>
        </Card>
      ) : (
        <Card tight>
          <Items label={t('titles.results')}>
            {orders.map(({ id, display, status, orderedAt }) => {
              const name = named(display, (term) => t(`terms.${term}`));
              const date = times.day(orderedAt);
              return (
                <Item
                  key={id}
                  lead={<Star {...LOOK[status]} size={56} />}
                  title={<bdi>{name}</bdi>}
                  about={t('patient.results.ordered', { date, status: t(`labStatus.${status}`) })}
                >
                  {status === 'RESULTED' && (
                    <Link
                      className={button.main}
                      href={`/results/${id}`}
                      aria-label={t('patient.results.seeOf', { name, date })}
                    >
                      {t('patient.results.see')}
                    </Link>
                  )}
                </Item>
              );
            })}
          </Items>
        </Card>
      )}
      <Pager page={shown} totalPages={totalPages} hrefFor={(number) => `/results?page=${number}`} />
    </>
  );
}
