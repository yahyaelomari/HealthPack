/** Where things go in a chart of one value over time. Only numbers, so that it can be tested without a browser. */
export interface Scale {
  x(time: number): number;
  y(value: number): number;
  /** Round numbers for the lines behind the values, lowest first */
  ticks: number[];
}

export interface Frame {
  left: number;
  right: number;
  top: number;
  bottom: number;
}

const STEPS = [1, 2, 2.5, 5, 10];
const WANTED_LINES = 4;

/** @param numbers everything that has to be visible, the limits of the normal range included */
export function scaleFor(times: number[], numbers: number[], frame: Frame): Scale {
  const [first, last] = [Math.min(...times), Math.max(...times)];
  const [lowest, highest] = [Math.min(...numbers), Math.max(...numbers)];
  const spread = highest - lowest || Math.abs(highest) || 1;
  const step = roundStep(spread / WANTED_LINES);
  const from = Math.floor(lowest / step) * step;
  const to = Math.ceil(highest / step) * step === from ? from + step : Math.ceil(highest / step) * step;
  const lines = Math.round((to - from) / step);
  return {
    // One moment only, such as two values of the same tube, stands in the middle
    x: (time) =>
      last === first
        ? (frame.left + frame.right) / 2
        : frame.left + ((time - first) / (last - first)) * (frame.right - frame.left),
    y: (value) => frame.bottom - ((value - from) / (to - from)) * (frame.bottom - frame.top),
    // 0.1 + 0.2 is 0.30000000000000004 here too
    ticks: Array.from({ length: lines + 1 }, (_, line) => Number((from + line * step).toPrecision(12))),
  };
}

function roundStep(rough: number): number {
  const size = 10 ** Math.floor(Math.log10(rough));
  return (STEPS.find((step) => step * size >= rough) ?? 10) * size;
}
