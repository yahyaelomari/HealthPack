import type { components } from '@/api/lab';

type Order = components['schemas']['LabOrderResponse'];
type Value = components['schemas']['LabResultResponse'];

const STATUS: Record<Order['status'], string> = {
  ORDERED: 'Waiting for the laboratory',
  RESULTED: 'The results are here',
  CANCELLED: 'Cancelled',
};

const FLAG: Record<NonNullable<Value['flag']>, string> = {
  NORMAL: 'Normal',
  LOW: 'Below normal',
  HIGH: 'Above normal',
  CRITICAL_LOW: 'Far below normal',
  CRITICAL_HIGH: 'Far above normal',
};

/** GraphQL sends decimal numbers as text. */
interface Range {
  referenceLow: number | string | null;
  referenceHigh: number | string | null;
}

export const statusInWords = (status: Order['status']): string => STATUS[status];

/** Nothing when nobody can say. That isn't the same as normal. */
export const flagInWords = (flag: Value['flag']): string => (flag ? FLAG[flag] : 'No normal range given');

export const isCritical = (flag: Value['flag']): boolean => flag === 'CRITICAL_LOW' || flag === 'CRITICAL_HIGH';

/** "3.5 to 5.1", "up to 5.2", "from 60", or nothing */
export function normalRange({ referenceLow: low, referenceHigh: high }: Range) {
  if (low !== null && high !== null) {
    return `${low} to ${high}`;
  }
  if (high !== null) {
    return `up to ${high}`;
  }
  return low === null ? null : `from ${low}`;
}
