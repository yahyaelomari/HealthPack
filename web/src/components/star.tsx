import type { ReactNode } from 'react';
import { type IconName, IconShape } from './icon';
import styles from './star.module.css';

/** An eight-pointed tile on 100 by 100. */
export const STAR =
  'M98 50L83.94 64.06L83.94 83.94L64.06 83.94L50 98L35.94 83.94L16.06 83.94L16.06 64.06L2 50L16.06 35.94L16.06 16.06L35.94 16.06L50 2L64.06 16.06L83.94 16.06L83.94 35.94z';

export type Tone = 'emerald' | 'cobalt' | 'saffron' | 'red' | 'ink' | 'pale' | 'white';

interface Props {
  tone: Tone;
  /** Its width and height, in pixels. */
  size?: number;
  /** The colour of its edge, for a white one. */
  edge?: Tone;
}

/** A tile with a drawing on it. The words next to it say the same. */
export function Star({ icon, tone, size = 52, edge }: Readonly<Props & { icon: IconName }>) {
  // A drawing on a small tile needs more of it to be seen
  const room = size < 40 ? 58 : 46;
  return (
    <Tile tone={tone} size={size} edge={edge}>
      <svg x={50 - room / 2} y={50 - room / 2} width={room} height={room} viewBox="0 0 24 24">
        <IconShape name={icon} />
      </svg>
    </Tile>
  );
}

/** A tile with the first letters of a name on it. */
export function NameStar({ name, tone, size = 56, edge }: Readonly<Props & { name: string }>) {
  return (
    <Tile tone={tone} size={size} edge={edge}>
      <text className={styles.letters} x="50" y="50" dy="0.36em">
        {lettersOf(name)}
      </text>
    </Tile>
  );
}

/** Letters of a month's name. "décembre" is wider than the tile at the usual size. */
const LONG = 7;

/** A tile with a day on it: the number, and the month below. */
export function DayStar({ number, month, tone, size = 104, edge }: Readonly<Props & { number: string; month?: string }>) {
  return (
    <Tile tone={tone} size={size} edge={edge}>
      <text className={month ? styles.number : styles.numberAlone} x="50" y={month ? 50 : 63}>
        {number}
      </text>
      {month && (
        <text className={month.length > LONG ? styles.longMonth : styles.month} x="50" y="66">
          {month}
        </text>
      )}
    </Tile>
  );
}

function Tile({ tone, size, edge, children }: Readonly<Props & { children: ReactNode }>) {
  return (
    <svg className={styles.star} width={size} height={size} viewBox="0 0 100 100" data-tone={tone} data-edge={edge} aria-hidden="true">
      <path className={styles.tile} d={STAR} />
      {children}
    </svg>
  );
}

/** "Dr. Jamie Doe" is JD: titles don't count. */
export function lettersOf(name: string): string {
  const parts = name.split(/\s+/).filter((part) => part !== '' && !part.endsWith('.'));
  const letters = [parts.at(0), parts.length > 1 ? parts.at(-1) : undefined].map((part) => [...(part ?? '')][0] ?? '');
  return letters.join('').toLocaleUpperCase();
}

const TONES: readonly Tone[] = ['emerald', 'cobalt', 'red', 'saffron', 'ink'];

/** The same person has the same colour everywhere. */
export function toneOf(id: string): Tone {
  const sum = [...id].reduce((total, letter) => total + (letter.codePointAt(0) ?? 0), 0);
  return TONES[sum % TONES.length] ?? 'emerald';
}
