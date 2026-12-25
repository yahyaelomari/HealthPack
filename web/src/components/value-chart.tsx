'use client';

import { type KeyboardEvent, type PointerEvent, useEffect, useRef, useState } from 'react';
import { useLocale, useTranslations } from 'use-intl';
import { figure } from '@/lib/figures';
import { STAR, type Tone } from './star';
import { scaleFor } from './value-scale';
import styles from './value-chart.module.css';

export interface Point {
  id: string;
  /** Milliseconds */
  time: number;
  value: number;
  /** The value and the day as a person reads them */
  text: string;
  day: string;
  /** The same day, short enough for both ends of the axis to fit on a phone */
  axisDay: string;
  words: string;
  tone: Tone;
}

interface Props {
  name: string;
  unit: string;
  /** Oldest first, at least two */
  points: Point[];
  low: number | null;
  high: number | null;
}

const HEIGHT = 280;
const FRAME = { left: 52, right: 24, top: 20, bottom: 34 };
/** How wide the star of a value is. */
const STAR_SIZE = 24;
const SHOWN_STAR_SIZE = 32;
const WIDTH_BEFORE_MEASURING = 640;

/** The drawing runs from left to right. A date in it keeps the direction of its own language, with two invisible signs. */
const isolated = (text = '') => `\u2068${text}\u2069`;

/**
 * One value over time, with the normal range behind it. The line above the chart tells the newest value, or the one that
 * someone points at. The page shows the same numbers as a table.
 */
export function ValueChart({ name, unit, points, low, high }: Readonly<Props>) {
  const t = useTranslations();
  const locale = useLocale();
  const comma = t('common.comma');
  const box = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState(WIDTH_BEFORE_MEASURING);
  const [chosen, setChosen] = useState<number | null>(null);

  // Drawn at its real width: a picture that shrinks on a phone would shrink its text too
  useEffect(() => {
    const element = box.current;
    if (!element || typeof ResizeObserver === 'undefined') {
      return;
    }
    const observer = new ResizeObserver(() => setWidth(Math.max(element.clientWidth, 240)));
    observer.observe(element);
    return () => observer.disconnect();
  }, []);

  const frame = { left: FRAME.left, right: width - FRAME.right, top: FRAME.top, bottom: HEIGHT - FRAME.bottom };
  const limits = [low, high].filter((limit) => limit !== null);
  const scale = scaleFor(
    points.map((point) => point.time),
    [...points.map((point) => point.value), ...limits],
    frame,
  );
  const newest = points.length - 1;
  const shown = points[chosen ?? newest];
  const first = points[0];
  if (!shown || !first) {
    return null;
  }
  const bandTop = high === null ? frame.top : scale.y(high);
  const bandBottom = low === null ? frame.bottom : scale.y(low);

  function pointAt(event: PointerEvent<SVGSVGElement>) {
    const x = event.clientX - event.currentTarget.getBoundingClientRect().left;
    const distances = points.map((point) => Math.abs(scale.x(point.time) - x));
    setChosen(distances.indexOf(Math.min(...distances)));
  }

  function step(event: KeyboardEvent) {
    const by = { ArrowLeft: -1, ArrowRight: 1 }[event.key];
    if (by) {
      event.preventDefault();
      setChosen(Math.min(Math.max((chosen ?? newest) + by, 0), newest));
    }
  }

  return (
    <figure className={styles.chart}>
      <figcaption>
        <strong>
          <bdi>
            {shown.text} {unit}
          </bdi>
        </strong>
        <span>
          {shown.words}
          {comma}
          {shown.day}
        </span>
      </figcaption>
      <div
        ref={box}
        className={styles.plot}
        role="slider"
        tabIndex={0}
        aria-label={t('chart.over', { name })}
        aria-valuemin={1}
        aria-valuemax={points.length}
        aria-valuenow={(chosen ?? newest) + 1}
        aria-valuetext={[`${shown.text} ${unit}`, shown.words, shown.day].join(comma)}
        onKeyDown={step}
        onBlur={() => setChosen(null)}
      >
        <svg
          width={width}
          height={HEIGHT}
          aria-hidden="true"
          onPointerMove={pointAt}
          onPointerDown={pointAt}
          onPointerLeave={() => setChosen(null)}
        >
          {limits.length > 0 && (
            <>
              <rect
                className={styles.normal}
                x={frame.left}
                y={bandTop}
                width={frame.right - frame.left}
                height={Math.max(bandBottom - bandTop, 0)}
              />
              <text className={styles.label} x={frame.left + 8} y={bandTop + 17}>
                {t('common.normal')}
              </text>
            </>
          )}
          {scale.ticks.map((tick) => (
            <g key={tick}>
              <line className={styles.grid} x1={frame.left} x2={frame.right} y1={scale.y(tick)} y2={scale.y(tick)} />
              <text className={styles.tick} x={frame.left - 8} y={scale.y(tick) + 4} textAnchor="end">
                {figure(tick, locale)}
              </text>
            </g>
          ))}
          <text className={styles.tick} x={frame.left} y={HEIGHT - 8}>
            {isolated(first.axisDay)}
          </text>
          <text className={styles.tick} x={frame.right} y={HEIGHT - 8} textAnchor="end">
            {isolated(points[newest]?.axisDay)}
          </text>
          {chosen !== null && (
            <line
              className={styles.pointer}
              x1={scale.x(shown.time)}
              x2={scale.x(shown.time)}
              y1={frame.top}
              y2={frame.bottom}
            />
          )}
          <polyline
            className={styles.line}
            points={points.map((point) => `${scale.x(point.time)},${scale.y(point.value)}`).join(' ')}
          />
          {points.map((point) => {
            const size = point === shown ? SHOWN_STAR_SIZE : STAR_SIZE;
            return (
              <svg
                key={point.id}
                x={scale.x(point.time) - size / 2}
                y={scale.y(point.value) - size / 2}
                width={size}
                height={size}
                viewBox="0 0 100 100"
              >
                <path className={styles.star} data-tone={point.tone} d={STAR} />
              </svg>
            );
          })}
        </svg>
      </div>
    </figure>
  );
}
