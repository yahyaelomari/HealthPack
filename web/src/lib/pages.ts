/** The page asked for in the address bar, counted from 1. Services count from 0. */
export function pageNumber(text: unknown): number {
  const number = typeof text === 'string' && /^\d{1,6}$/.test(text) ? Number(text) : 1;
  return Math.max(number, 1) - 1;
}
