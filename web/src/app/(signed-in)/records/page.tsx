import type { Metadata } from 'next';
import { RecordSearch } from './record-search';

export const metadata: Metadata = { title: 'Patients' };

/** For practitioners. patient-service decides who may search. */
export default function Records() {
  return <RecordSearch />;
}
