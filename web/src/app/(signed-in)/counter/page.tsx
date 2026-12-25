import { settings } from '@/lib/settings';
import { titled } from '@/lib/words';
import { PharmacyCounter } from '../pharmacy-counter';

export const generateMetadata = () => titled('counter');

/** The start of a pharmacist. */
export default function Counter() {
  return <PharmacyCounter zone={settings().clinicTimeZone} />;
}
