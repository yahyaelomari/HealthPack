import Link from 'next/link';
import button from '@/components/button.module.css';
import { Card, Row } from '@/components/card';
import { Icon } from '@/components/icon';
import { PageHead } from '@/components/page-head';
import { ProblemNote } from '@/components/problem-note';
import { RangeScale } from '@/components/range-scale';
import { Star } from '@/components/star';
import { clock, figures } from '@/lib/clock';
import { labReport, type LabValue } from '@/lib/lab';
import { flagInWords, isCritical, lookOfFlag, normalRange } from '@/lib/lab-words';
import { me } from '@/lib/me';
import { patientNames } from '@/lib/practice';
import { named } from '@/lib/terms';
import { unitInWords } from '@/lib/units';
import { allWords, titled } from '@/lib/words';
import { WriteTo } from '../../chat/chat-buttons';
import styles from './report.module.css';

export const generateMetadata = () => titled('result');

/** For the patient, and for the practitioner who follows an alert. */
export default async function LabReport({ params }: PageProps<'/results/[id]'>) {
  const [answer, who, t, times] = await Promise.all([labReport((await params).id), me(), allWords(), clock()]);
  if (!answer.ok) {
    return <ProblemNote problem={answer.problem} />;
  }
  const { order, values } = answer.data;
  const isMine = who.ok && who.data.patientId === order.patientId;
  const patientName = isMine ? null : (await patientNames([order.patientId])).get(order.patientId);
  const ordered = t('patient.results.ordered', {
    date: times.day(order.orderedAt),
    status: t(`labStatus.${order.status}`),
  });
  return (
    <>
      <PageHead
        title={<bdi>{named(order.display, (term) => t(`terms.${term}`))}</bdi>}
        about={
          <>
            {!isMine && (
              <p>
                {patientName
                  ? t.rich('patient.result.for', { name: patientName, bdi: (name) => <bdi>{name}</bdi> })
                  : t('patient.result.forNobody')}
              </p>
            )}
            <p>{ordered}</p>
          </>
        }
        back={isMine ? { href: '/results', label: t('patient.results.all') } : undefined}
      >
        {isMine && order.status === 'RESULTED' && (
          <Link className={button.quiet} href="/documents">
            <Icon name="download" />
            {t('patient.result.signed')}
          </Link>
        )}
      </PageHead>
      {isMine && values.some(({ flag }) => isCritical(flag)) && (
        <Card shade="red">
          <Row>
            <Star icon="alert" tone="red" size={72} />
            <div className={styles.urgent}>
              <h2>{t('patient.result.urgent')}</h2>
              <p>{t('patient.result.urgentText')}</p>
            </div>
            <WriteTo whom={{ practitionerId: order.practitionerId }} label={t('patient.write')} look="danger" />
          </Row>
        </Card>
      )}
      {values.length > 0 && (
        <Card>
          <ul className={styles.values} aria-label={t('patient.result.values')}>
            {values.map((value) => (
              <Value key={value.id} value={value} isMine={isMine} />
            ))}
          </ul>
        </Card>
      )}
      {isMine && <p className={styles.note}>{t('patient.result.meaning')}</p>}
    </>
  );
}

async function Value({ value, isMine }: Readonly<{ value: LabValue; isMine: boolean }>) {
  const [t, say] = await Promise.all([allWords(), figures()]);
  const { code, display, unit, referenceLow: low, referenceHigh: high, flag } = value;
  const name = <bdi>{named(display, (term) => t(`terms.${term}`))}</bdi>;
  const look = lookOfFlag(flag);
  const normal = normalRange(value, t, say);
  return (
    <li>
      <div className={styles.name}>
        {isMine ? <Link href={`/results/values/${encodeURIComponent(code)}`}>{name}</Link> : <strong>{name}</strong>}
        <p className={styles.meaning}>
          <Star {...look} size={28} />
          {flagInWords(flag, t)}
        </p>
      </div>
      <p className={styles.measured}>
        <bdi>
          <strong>{say(value.value)}</strong> {unitInWords(unit)}
        </bdi>
      </p>
      <div className={styles.scale}>
        <RangeScale
          value={value.value}
          low={low}
          high={high}
          tone={look.tone}
          lowText={low === null ? null : say(low)}
          highText={high === null ? null : say(high)}
        />
        {normal && <small>{t('range.normal', { range: normal })}</small>}
      </div>
    </li>
  );
}
