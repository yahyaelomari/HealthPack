import type { ReactNode } from 'react';
import type { IconName } from '@/components/icon';
import { Star } from '@/components/star';
import { words } from '@/lib/words';
import styles from './steps.module.css';

const STEPS: { name: 'who' | 'when' | 'why'; icon: IconName }[] = [
  { name: 'who', icon: 'people' },
  { name: 'when', icon: 'calendar' },
  { name: 'why', icon: 'chat' },
];

/** The way to an appointment. `at` is the step that this page is, and `says` what is known about each. */
export async function Steps({ at, says }: Readonly<{ at: number; says: [who: ReactNode, when: ReactNode, why: ReactNode] }>) {
  const t = await words('patient.book.steps');
  return (
    <ol className={styles.steps} aria-label={t('label')}>
      {STEPS.map(({ name, icon }, step) => (
        <li key={name} aria-current={step === at ? 'step' : undefined}>
          {step < at ? (
            <Star icon="check" tone="emerald" size={50} />
          ) : (
            <Star icon={icon} tone={step === at ? 'saffron' : 'white'} edge={step === at ? undefined : 'pale'} size={50} />
          )}
          <span>
            {t(name)}
            <strong>{says[step]}</strong>
          </span>
        </li>
      ))}
    </ol>
  );
}
