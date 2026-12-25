import { useTranslations } from 'use-intl';
import styles from './week.module.css';
import { DAYS, linesOf, type Period, spanOf, STEP } from './periods';

const PER_HOUR = 60 / STEP;

/**
 * The week as a drawing, in which each stretch of work can be pressed. A table, because its cells can be as wide as the
 * time is long without an inline style, and because it turns around by itself in Arabic.
 */
export function Week({
  periods,
  open,
  onOpen,
}: Readonly<{ periods: Period[]; open: number | null; onOpen: (key: number) => void }>) {
  const t = useTranslations('office.hours');
  const span = spanOf(periods);
  const hours = span.until - span.from;
  return (
    <div className={styles.scroll}>
      <table className={styles.week} role="presentation">
        <colgroup>
          <col className={styles.names} />
          <col span={hours * PER_HOUR} />
        </colgroup>
        <thead aria-hidden="true">
          <tr>
            <th />
            {Array.from({ length: Math.ceil(hours / 2) }, (_, at) => {
              const hour = span.from + 2 * at + 1;
              // In the middle of two hours is the one between them
              return hour < span.until ? (
                <td key={hour} colSpan={2 * PER_HOUR}>
                  {hour}:00
                </td>
              ) : (
                <td key={hour} colSpan={PER_HOUR} />
              );
            })}
          </tr>
        </thead>
        {DAYS.map((day) => {
          const lines = linesOf(
            periods.filter((one) => one.day === day),
            span,
          );
          return (
            <tbody key={day}>
              {lines.length === 0 && (
                <tr>
                  <th>{t(`days.${day}`)}</th>
                  <td className={styles.off} colSpan={hours * PER_HOUR}>
                    {t('off')}
                  </td>
                </tr>
              )}
              {lines.map((pieces, line) => (
                <tr key={line}>
                  {line === 0 && <th rowSpan={lines.length}>{t(`days.${day}`)}</th>}
                  {pieces.map(({ width, period }, at) => (
                    <td key={at} colSpan={width}>
                      {period && (
                        <button
                          className={styles.period}
                          type="button"
                          aria-pressed={period.key === open}
                          aria-label={t('period', {
                            day: t(`days.${day}`),
                            from: period.from,
                            until: period.to,
                            minutes: period.slotMinutes,
                          })}
                          onClick={() => onOpen(period.key)}
                        >
                          <span className={styles.whole}>{t('range', { from: period.from, until: period.to })}</span>
                          <span className={styles.begin}>{period.from}</span>
                        </button>
                      )}
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          );
        })}
      </table>
    </div>
  );
}
