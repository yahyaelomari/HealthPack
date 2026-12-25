import Link from 'next/link';
import { words } from '@/lib/words';
import styles from './tabs.module.css';

/** A few pages, or states of a list, next to each other. */
export function Tabs({
  label,
  tabs,
  current,
}: Readonly<{ label: string; tabs: { href: string; label: string }[]; current: string }>) {
  return (
    <nav className={styles.tabs} aria-label={label}>
      {tabs.map((tab) => (
        <Link key={tab.href} href={tab.href} aria-current={tab.href === current ? 'page' : undefined}>
          {tab.label}
        </Link>
      ))}
    </nav>
  );
}

const RECORD = [
  { href: '/record', name: 'overview' },
  { href: '/results', name: 'results' },
  { href: '/prescriptions', name: 'prescriptions' },
  { href: '/documents', name: 'documents' },
] as const;

/** The parts of a patient's own record. */
export async function RecordTabs({ current }: Readonly<{ current: (typeof RECORD)[number]['href'] }>) {
  const t = await words('tabs');
  return <Tabs label={t('record')} tabs={RECORD.map(({ href, name }) => ({ href, label: t(name) }))} current={current} />;
}

const SETTINGS = [
  { href: '/messages', name: 'messages' },
  { href: '/privacy', name: 'privacy' },
] as const;

export async function SettingsTabs({ current }: Readonly<{ current: (typeof SETTINGS)[number]['href'] }>) {
  const t = await words('tabs');
  return <Tabs label={t('settings')} tabs={SETTINGS.map(({ href, name }) => ({ href, label: t(name) }))} current={current} />;
}
