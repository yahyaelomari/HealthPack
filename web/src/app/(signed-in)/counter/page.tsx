import type { Metadata } from 'next';
import { PharmacyCounter } from '../pharmacy-counter';

export const metadata: Metadata = { title: 'Hand out' };

/** The start of a pharmacist. */
export default function Counter() {
  return <PharmacyCounter />;
}
