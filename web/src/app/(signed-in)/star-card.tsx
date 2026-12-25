import type { ReactNode } from 'react';
import { Card } from '@/components/card';
import type { IconName } from '@/components/icon';
import { Star, type Tone } from '@/components/star';
import styles from './star-card.module.css';

/** A card for one thing that can be done, with its tile next to its title. */
export function StarCard({
  icon,
  tone,
  title,
  children,
}: Readonly<{ icon: IconName; tone: Tone; title: string; children: ReactNode }>) {
  return (
    <section aria-label={title}>
      <Card>
        <div className={styles.head}>
          <Star icon={icon} tone={tone} size={56} />
          <h2>{title}</h2>
        </div>
        {children}
      </Card>
    </section>
  );
}
