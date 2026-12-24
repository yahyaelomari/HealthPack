import type { Metadata } from 'next';
import { AdminHome } from '../admin-home';

export const metadata: Metadata = { title: 'Patients' };

/** The start of an administrator. */
export default function Patients() {
  return <AdminHome />;
}
