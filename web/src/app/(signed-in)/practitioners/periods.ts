import type { WorkingHours } from './actions';

export const DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'] as const;

/** One stretch of work, as the form has it: "09:00" until "12:00". */
export type Period = Required<WorkingHours> & { key: number };

/** Something in a line of the drawing, or the room between two of them. In steps. */
export type Piece = { width: number; period?: Period };

/** How long an appointment can be, in minutes, as scheduling-service takes it. */
export const SLOT = { least: 5, most: 240 };

export const STEP = 5;
const HOUR = 60;
/** What the drawing shows at least, in hours. */
const [FIRST, LAST] = [8, 18];
/** Something shorter couldn't be pressed, and hours that end before they begin have no length at all. */
const SHORTEST = 45;

/** A field that somebody is still typing in is empty, and the drawing stays where it is meanwhile. */
const minutesOf = (time: string) => {
  const [hours, minutes] = time.split(':').map(Number);
  return time === '' ? FIRST * HOUR : (hours ?? 0) * HOUR + (minutes ?? 0);
};
const placeOf = ({ from, to }: Period) => {
  const start = minutesOf(from);
  return { start, end: Math.min(Math.max(minutesOf(to), start + SHORTEST), 24 * HOUR) };
};

/** What the fields ask for. Only those of one period are on the page, so the browser can't check the others. */
export const isComplete = ({ from, to, slotMinutes }: Period) =>
  from !== '' && to !== '' && Number.isInteger(slotMinutes) && slotMinutes >= SLOT.least && slotMinutes <= SLOT.most;

/** The hours that the drawing begins and ends with. */
export function spanOf(periods: Period[]): { from: number; until: number } {
  const places = periods.map(placeOf);
  return {
    from: Math.min(FIRST, ...places.map(({ start }) => Math.floor(start / HOUR))),
    until: Math.max(LAST, ...places.map(({ end }) => Math.ceil(end / HOUR))),
  };
}

/** One line of the drawing for a day. Hours that overlap need another one, or one would hide the other. */
export function linesOf(periods: Period[], span: { from: number; until: number }): Piece[][] {
  const lines: { pieces: Piece[]; end: number }[] = [];
  for (const period of periods.toSorted((a, b) => a.from.localeCompare(b.from))) {
    const { start, end } = placeOf(period);
    let line = lines.find((one) => one.end <= start);
    if (!line) {
      line = { pieces: [], end: span.from * HOUR };
      lines.push(line);
    }
    addRoom(line.pieces, start - line.end);
    line.pieces.push({ width: Math.round((end - start) / STEP), period });
    line.end = end;
  }
  return lines.map(({ pieces, end }) => {
    addRoom(pieces, span.until * HOUR - end);
    return pieces;
  });
}

function addRoom(pieces: Piece[], minutes: number): void {
  const width = Math.round(minutes / STEP);
  if (width > 0) {
    pieces.push({ width });
  }
}
