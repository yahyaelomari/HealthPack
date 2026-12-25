import { STAR, type Tone } from './star';
import styles from './range-scale.module.css';

interface Props {
  value: number;
  low: number | null;
  high: number | null;
  tone: Tone;
  /** The limits as people read them. */
  lowText: string | null;
  highText: string | null;
}

const LEFT = 20;
const RIGHT = 380;

/** Where a value is, compared to what is normal. The words next to it say the same, so nobody has to hear about it. */
export function RangeScale({ value, low, high, tone, lowText, highText }: Readonly<Props>) {
  if (low === null && high === null) {
    return null;
  }
  const at = scaleOf(value, low, high);
  const from = low === null ? LEFT : at(low);
  const until = high === null ? RIGHT : at(high);
  const x = at(value);
  return (
    <svg className={styles.scale} viewBox="0 0 400 66" aria-hidden="true">
      <rect className={styles.all} x={LEFT} y="20" width={RIGHT - LEFT} height="12" rx="6" />
      <rect className={styles.normal} x={from} y="20" width={Math.max(until - from, 0)} height="12" />
      <svg x={x - 22} y="4" width="44" height="44" viewBox="0 0 100 100">
        <path className={styles.star} data-tone={tone} d={STAR} />
      </svg>
      {lowText !== null && (
        <text x={from} y="61">
          {lowText}
        </text>
      )}
      {highText !== null && (
        <text x={until} y="61">
          {highText}
        </text>
      )}
    </svg>
  );
}

/** As much room on both sides as the normal range is wide, or more when the value is further away. */
export function scaleOf(value: number, low: number | null, high: number | null): (value: number) => number {
  const [first, last] = [low ?? 0, high ?? (low ?? 0) * 2];
  const room = Math.max(last - first, Math.abs(last) * 0.1, Number.EPSILON);
  const start = Math.min(low === null ? first : first - room * 0.7, value - room * 0.15);
  const end = Math.max(high === null ? last : last + room * 0.7, value + room * 0.15);
  return (one) => Math.round((LEFT + ((one - start) / (end - start)) * (RIGHT - LEFT)) * 10) / 10;
}
